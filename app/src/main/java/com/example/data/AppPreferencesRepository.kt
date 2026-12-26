package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.debug.DebugKeypadButton
import com.example.protocol.ActionProtocolProfile
import com.example.protocol.BUILTIN_GAMEPAD_PROTOCOL_ID
import com.example.protocol.ProtocolValidator
import com.example.vip.DrivingReportRecord
import com.example.vip.VipLocalStats
import com.example.vip.VipMedalEvaluator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ble_car_classroom_prefs")

data class SavedCharacteristicSelection(
    val serviceUuid: String,
    val characteristicUuid: String
)

data class AppSettingsState(
    val enterLastModeOnStartup: Boolean = false,
    val lastSelectedMode: String = "drive", // "drive" | "debug" | "lab"
    val autoReconnectLastDevice: Boolean = false,
    val lastConnectedMac: String = "",
    val hideUnnamedDevices: Boolean = true,
    val onlyStrongestFiveDevices: Boolean = false, // 第三步：只看信号最强的 5 个
    val defaultProtocolId: String = BUILTIN_GAMEPAD_PROTOCOL_ID,
    val customProfiles: List<ActionProtocolProfile> = listOf(ActionProtocolProfile.createSampleStudentProfile()),
    val macToProtocolId: Map<String, String> = emptyMap(),
    val macToCharacteristic: Map<String, SavedCharacteristicSelection> = emptyMap(),
    val macToNickname: Map<String, String> = emptyMap(),
    // 摇杆与驾驶参数
    val appDeadzonePercent: Int = 10,          // 默认 10%，范围 5..25（动作协议固定 15%）
    val speedCurve: String = "exponential",    // "exponential" (轻微指数 u^1.4) | "linear" (线性)
    val carSpeedLimitL: Int = 40,              // 车端限速 L，默认 40 (10..100)
    val minStartDuty: Int = 25,                // 最小起步占空比，默认 25 (0..L)
    val sendFrequencyHz: Int = 20,             // 发送频率，默认 20Hz，范围 10..30Hz
    val hapticFeedbackEnabled: Boolean = true, // 触觉反馈
    val joystickOnLeft: Boolean = true,        // 摇杆在左(true) / 右(false)
    val horizontalBehavior: String = "strafe", // "strafe" (平移) | "rotate" (旋转)
    val controlStyle: String = "joystick",     // "joystick" (摇杆) | "dpad" (十字键)
    // 喇叭手机音效
    val phoneHornSoundEnabled: Boolean = false,
    val phoneHornTone: String = "dual",        // "single" (单音) | "dual" (双音) | "short" (短促)
    // 低电压提示阈值（默认开启，范围 5.0..8.4 V，步长 0.1，默认 6.8 V）
    val lowVoltageAlertEnabled: Boolean = true,
    val lowVoltageThresholdV: Float = 6.80f,
    // 教学显示（摇杆页默认展开“数据分解”面板）
    val teachingDissectDefaultExpanded: Boolean = false,
    // 调试模式设置与按键布局
    val debugCharset: String = "UTF-8",        // "UTF-8" | "GBK"
    val debugNewline: String = "\r\n",         // "\r\n" | "\n" | "\r"
    val debugRxBufferLimit: Int = 2000,        // 字符数，0 表示不限制，默认 2000
    val debugTxIntervalMs: Int = 20,           // ms，0 表示不限制，默认 20
    val debugEchoDetection: Boolean = true,    // 回显检测，默认开
    val debugSplitRatio: Float = 0.45f,        // 串口页接收区与发送区分隔线比例 (0.2f..0.75f)
    val debugKeypadColumns: Int = 3,           // 按键页列数，默认 3 (1..6)
    val debugKeypadStretchFill: Boolean = false, // 按键页“铺满”开关
    val debugKeypadButtons: List<DebugKeypadButton> = DebugKeypadButton.createDefaultKeypadButtons(),
    // 课堂实验完成状态 + VIP 彩蛋（纯本地、纯装饰）
    val completedLabIds: Set<Int> = emptySet(),
    val vipUnlocked: Boolean = false,
    val vipThemeId: String = "morning_blue",   // "morning_blue" | "warm_sand_green" | "heima" | "neon" | "aurora" | "amber"
    val vipJoystickShape: String = "circle",   // "circle" | "square" | "star" | "arrow" | "horse"
    val vipJoystickLightTrail: Boolean = false, // 摇杆光尾开关
    val vipLightBreathingGlow: Boolean = false, // 灯的呼吸光开关
    val vipDrivingReports: List<DrivingReportRecord> = emptyList(),
    val vipMedalUnlockDates: Map<String, String> = emptyMap(),
    val vipStats: VipLocalStats = VipLocalStats()
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val ENTER_LAST_MODE = booleanPreferencesKey("enter_last_mode_on_startup")
        val LAST_SELECTED_MODE = stringPreferencesKey("last_selected_mode")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect_last_device")
        val LAST_CONNECTED_MAC = stringPreferencesKey("last_connected_mac")
        val HIDE_UNNAMED = booleanPreferencesKey("hide_unnamed_devices")
        val ONLY_STRONGEST_FIVE = booleanPreferencesKey("only_strongest_five_devices")
        val DEFAULT_PROTOCOL_ID = stringPreferencesKey("default_protocol_id")
        val CUSTOM_PROFILES_JSON = stringPreferencesKey("custom_profiles_json")
        val MAC_TO_PROTOCOL_JSON = stringPreferencesKey("mac_to_protocol_json")
        val MAC_TO_CHAR_JSON = stringPreferencesKey("mac_to_char_json")
        val MAC_TO_NICKNAME_JSON = stringPreferencesKey("mac_to_nickname_json")

        val DEADZONE_PERCENT = intPreferencesKey("app_deadzone_percent")
        val SPEED_CURVE = stringPreferencesKey("speed_curve")
        val CAR_SPEED_LIMIT_L = intPreferencesKey("car_speed_limit_l")
        val MIN_START_DUTY = intPreferencesKey("min_start_duty")
        val SEND_FREQ_HZ = intPreferencesKey("send_frequency_hz")
        val HAPTIC_ENABLED = booleanPreferencesKey("haptic_feedback_enabled")
        val JOYSTICK_ON_LEFT = booleanPreferencesKey("joystick_on_left")
        val HORIZONTAL_BEHAVIOR = stringPreferencesKey("horizontal_behavior")
        val CONTROL_STYLE = stringPreferencesKey("control_style")

        val PHONE_HORN_ENABLED = booleanPreferencesKey("phone_horn_sound_enabled")
        val PHONE_HORN_TONE = stringPreferencesKey("phone_horn_tone")
        val LOW_VOLTAGE_ENABLED = booleanPreferencesKey("low_voltage_alert_enabled")
        val LOW_VOLTAGE_V = floatPreferencesKey("low_voltage_threshold_v")
        val TEACHING_DISSECT_EXPANDED = booleanPreferencesKey("teaching_dissect_default_expanded")

        val DEBUG_CHARSET = stringPreferencesKey("debug_charset")
        val DEBUG_NEWLINE = stringPreferencesKey("debug_newline")
        val DEBUG_RX_BUFFER_LIMIT = intPreferencesKey("debug_rx_buffer_limit")
        val DEBUG_TX_INTERVAL_MS = intPreferencesKey("debug_tx_interval_ms")
        val DEBUG_ECHO_DETECTION = booleanPreferencesKey("debug_echo_detection")
        val DEBUG_SPLIT_RATIO = floatPreferencesKey("debug_split_ratio")
        val DEBUG_KEYPAD_COLUMNS = intPreferencesKey("debug_keypad_columns")
        val DEBUG_KEYPAD_STRETCH_FILL = booleanPreferencesKey("debug_keypad_stretch_fill")
        val DEBUG_KEYPAD_BUTTONS_JSON = stringPreferencesKey("debug_keypad_buttons_json")

        val COMPLETED_LABS_CSV = stringPreferencesKey("completed_lab_ids_csv")
        val VIP_UNLOCKED = booleanPreferencesKey("vip_unlocked")
        val VIP_THEME_ID = stringPreferencesKey("vip_theme_id")
        val VIP_JOYSTICK_SHAPE = stringPreferencesKey("vip_joystick_shape")
        val VIP_JOYSTICK_LIGHT_TRAIL = booleanPreferencesKey("vip_joystick_light_trail")
        val VIP_LIGHT_BREATHING_GLOW = booleanPreferencesKey("vip_light_breathing_glow")
        val LEGACY_VIP_CAR_LIVERY_ID = stringPreferencesKey("vip_car_livery_id")
        val LEGACY_VIP_TIRE_MARKS_ENABLED = booleanPreferencesKey("vip_tire_marks_enabled")
        val LEGACY_VIP_CHALLENGE_SCORES_JSON = stringPreferencesKey("vip_challenge_scores_json")
        val VIP_DRIVING_REPORTS_JSON = stringPreferencesKey("vip_driving_reports_json")
        val VIP_MEDAL_UNLOCK_DATES_JSON = stringPreferencesKey("vip_medal_unlock_dates_json")

        val VIP_TOTAL_DRIVE_SEC = longPreferencesKey("vip_total_drive_sec")
        val VIP_LONGEST_CONT_SEC = longPreferencesKey("vip_longest_cont_sec")
        val VIP_LONGEST_CONN_SEC = longPreferencesKey("vip_longest_conn_sec")
        val VIP_CONN_COUNT = intPreferencesKey("vip_conn_count")
        val VIP_HORN_COUNT = intPreferencesKey("vip_horn_count")
        val VIP_DIR_SWITCH_COUNT = intPreferencesKey("vip_dir_switch_count")
        val VIP_MAX_SWITCHES_60S = intPreferencesKey("vip_max_switches_60s")
        val VIP_DEBUG_HEX_SENT_COUNT = intPreferencesKey("vip_debug_hex_sent_count")
        val VIP_PROTOCOL_ENGINEER_UNLOCKED = booleanPreferencesKey("vip_protocol_engineer_unlocked")
    }

    val settingsFlow: Flow<AppSettingsState> = context.dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
            val profilesJson = prefs[Keys.CUSTOM_PROFILES_JSON]
            val profiles = if (profilesJson == null) {
                listOf(ActionProtocolProfile.createSampleStudentProfile())
            } else {
                parseProfilesList(profilesJson)
            }

            val limitL = (prefs[Keys.CAR_SPEED_LIMIT_L] ?: 40).coerceIn(10, 100)
            val minDuty = (prefs[Keys.MIN_START_DUTY] ?: 25).coerceIn(0, limitL)
            val completedSet = (prefs[Keys.COMPLETED_LABS_CSV] ?: "")
                .split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .filter { it in 1..7 }
                .toSet()

            val vipUnlocked = prefs[Keys.VIP_UNLOCKED] ?: false
            val savedThemeId = prefs[Keys.VIP_THEME_ID] ?: "morning_blue"
            // 旧数据迁移：如果未解锁 VIP 且保存的不是「晨雾蓝」，自动重置为「晨雾蓝」
            val effectiveThemeId = if (!vipUnlocked && savedThemeId != "morning_blue") {
                "morning_blue"
            } else {
                savedThemeId
            }

            AppSettingsState(
                enterLastModeOnStartup = prefs[Keys.ENTER_LAST_MODE] ?: false,
                lastSelectedMode = prefs[Keys.LAST_SELECTED_MODE] ?: "drive",
                autoReconnectLastDevice = prefs[Keys.AUTO_RECONNECT] ?: false,
                lastConnectedMac = prefs[Keys.LAST_CONNECTED_MAC] ?: "",
                hideUnnamedDevices = prefs[Keys.HIDE_UNNAMED] ?: true,
                onlyStrongestFiveDevices = prefs[Keys.ONLY_STRONGEST_FIVE] ?: false,
                defaultProtocolId = prefs[Keys.DEFAULT_PROTOCOL_ID] ?: BUILTIN_GAMEPAD_PROTOCOL_ID,
                customProfiles = profiles,
                macToProtocolId = parseStringMap(prefs[Keys.MAC_TO_PROTOCOL_JSON]),
                macToCharacteristic = parseCharMap(prefs[Keys.MAC_TO_CHAR_JSON]),
                macToNickname = parseStringMap(prefs[Keys.MAC_TO_NICKNAME_JSON]),
                appDeadzonePercent = (prefs[Keys.DEADZONE_PERCENT] ?: 10).coerceIn(5, 25),
                speedCurve = prefs[Keys.SPEED_CURVE] ?: "exponential",
                carSpeedLimitL = limitL,
                minStartDuty = minDuty,
                sendFrequencyHz = (prefs[Keys.SEND_FREQ_HZ] ?: 20).coerceIn(10, 30),
                hapticFeedbackEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
                joystickOnLeft = prefs[Keys.JOYSTICK_ON_LEFT] ?: true,
                horizontalBehavior = prefs[Keys.HORIZONTAL_BEHAVIOR] ?: "strafe",
                controlStyle = prefs[Keys.CONTROL_STYLE] ?: "joystick",
                phoneHornSoundEnabled = prefs[Keys.PHONE_HORN_ENABLED] ?: false,
                phoneHornTone = prefs[Keys.PHONE_HORN_TONE] ?: "dual",
                lowVoltageAlertEnabled = prefs[Keys.LOW_VOLTAGE_ENABLED] ?: true,
                lowVoltageThresholdV = (prefs[Keys.LOW_VOLTAGE_V] ?: 6.80f).coerceIn(5.0f, 8.4f),
                teachingDissectDefaultExpanded = prefs[Keys.TEACHING_DISSECT_EXPANDED] ?: false,
                debugCharset = prefs[Keys.DEBUG_CHARSET] ?: "UTF-8",
                debugNewline = prefs[Keys.DEBUG_NEWLINE] ?: "\r\n",
                debugRxBufferLimit = (prefs[Keys.DEBUG_RX_BUFFER_LIMIT] ?: 2000).coerceAtLeast(0),
                debugTxIntervalMs = (prefs[Keys.DEBUG_TX_INTERVAL_MS] ?: 20).coerceAtLeast(0),
                debugEchoDetection = prefs[Keys.DEBUG_ECHO_DETECTION] ?: true,
                debugSplitRatio = (prefs[Keys.DEBUG_SPLIT_RATIO] ?: 0.45f).coerceIn(0.20f, 0.75f),
                debugKeypadColumns = (prefs[Keys.DEBUG_KEYPAD_COLUMNS] ?: 3).coerceIn(1, 6),
                debugKeypadStretchFill = prefs[Keys.DEBUG_KEYPAD_STRETCH_FILL] ?: false,
                debugKeypadButtons = DebugKeypadButton.decodeList(prefs[Keys.DEBUG_KEYPAD_BUTTONS_JSON]),
                completedLabIds = completedSet,
                vipUnlocked = vipUnlocked,
                vipThemeId = effectiveThemeId,
                vipJoystickShape = if (vipUnlocked) (prefs[Keys.VIP_JOYSTICK_SHAPE] ?: "circle") else "circle",
                vipJoystickLightTrail = if (vipUnlocked) (prefs[Keys.VIP_JOYSTICK_LIGHT_TRAIL] ?: false) else false,
                vipLightBreathingGlow = if (vipUnlocked) (prefs[Keys.VIP_LIGHT_BREATHING_GLOW] ?: false) else false,
                vipDrivingReports = DrivingReportRecord.decodeList(prefs[Keys.VIP_DRIVING_REPORTS_JSON]),
                vipMedalUnlockDates = parseStringMap(prefs[Keys.VIP_MEDAL_UNLOCK_DATES_JSON])
                    .filterKeys { it !in VipMedalEvaluator.REMOVED_MEDAL_IDS },
                vipStats = VipLocalStats(
                    totalDrivingSeconds = (prefs[Keys.VIP_TOTAL_DRIVE_SEC] ?: 0L).coerceAtLeast(0L),
                    longestContinuousSeconds = (prefs[Keys.VIP_LONGEST_CONT_SEC] ?: 0L).coerceAtLeast(0L),
                    longestConnectedSeconds = (prefs[Keys.VIP_LONGEST_CONN_SEC] ?: 0L).coerceAtLeast(0L),
                    connectionCount = (prefs[Keys.VIP_CONN_COUNT] ?: 0).coerceAtLeast(0),
                    hornCount = (prefs[Keys.VIP_HORN_COUNT] ?: 0).coerceAtLeast(0),
                    directionSwitchCount = (prefs[Keys.VIP_DIR_SWITCH_COUNT] ?: 0).coerceAtLeast(0),
                    maxSwitchesIn60s = (prefs[Keys.VIP_MAX_SWITCHES_60S] ?: 0).coerceAtLeast(0),
                    debugHexSentCount = (prefs[Keys.VIP_DEBUG_HEX_SENT_COUNT] ?: 0).coerceAtLeast(0),
                    protocolEngineerUnlocked = prefs[Keys.VIP_PROTOCOL_ENGINEER_UNLOCKED] ?: false
                )
            )
        }

    suspend fun migrateLegacyThemeOnStartup() {
        context.dataStore.edit { prefs ->
            val unlocked = prefs[Keys.VIP_UNLOCKED] ?: false
            val savedTheme = prefs[Keys.VIP_THEME_ID]
            if (!unlocked && savedTheme != null && savedTheme != "morning_blue") {
                prefs[Keys.VIP_THEME_ID] = "morning_blue"
            }
            prefs.remove(Keys.LEGACY_VIP_CAR_LIVERY_ID)
            prefs.remove(Keys.LEGACY_VIP_TIRE_MARKS_ENABLED)
            prefs.remove(Keys.LEGACY_VIP_CHALLENGE_SCORES_JSON)

            val savedDates = parseStringMap(prefs[Keys.VIP_MEDAL_UNLOCK_DATES_JSON])
            if (savedDates.keys.any { it in VipMedalEvaluator.REMOVED_MEDAL_IDS }) {
                val cleanedDates = savedDates.filterKeys { it !in VipMedalEvaluator.REMOVED_MEDAL_IDS }
                prefs[Keys.VIP_MEDAL_UNLOCK_DATES_JSON] = encodeStringMap(cleanedDates)
            }

            val rawReports = prefs[Keys.VIP_DRIVING_REPORTS_JSON]
            if (!rawReports.isNullOrBlank()) {
                val realOnlyReports = DrivingReportRecord.decodeList(rawReports)
                prefs[Keys.VIP_DRIVING_REPORTS_JSON] = DrivingReportRecord.encodeList(realOnlyReports)
            }
        }
    }

    suspend fun setEnterLastModeOnStartup(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ENTER_LAST_MODE] = enabled }
    }

    suspend fun setLastSelectedMode(mode: String) {
        context.dataStore.edit { it[Keys.LAST_SELECTED_MODE] = mode }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setLastConnectedMac(mac: String) {
        context.dataStore.edit { it[Keys.LAST_CONNECTED_MAC] = mac }
    }

    suspend fun setHideUnnamedDevices(hide: Boolean) {
        context.dataStore.edit { it[Keys.HIDE_UNNAMED] = hide }
    }

    suspend fun setOnlyStrongestFiveDevices(onlyFive: Boolean) {
        context.dataStore.edit { it[Keys.ONLY_STRONGEST_FIVE] = onlyFive }
    }

    suspend fun markLabCompleted(labId: Int, completed: Boolean = true) {
        if (labId !in 1..7) return
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.COMPLETED_LABS_CSV] ?: "")
                .split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .filter { it in 1..7 }
                .toMutableSet()
            if (completed) current.add(labId) else current.remove(labId)
            prefs[Keys.COMPLETED_LABS_CSV] = current.sorted().joinToString(",")
        }
    }

    suspend fun setVipUnlocked(unlocked: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.VIP_UNLOCKED] = unlocked
            if (!unlocked) {
                prefs[Keys.VIP_THEME_ID] = "morning_blue"
            }
        }
    }

    suspend fun setVipThemeId(themeId: String) {
        context.dataStore.edit { prefs ->
            val unlocked = prefs[Keys.VIP_UNLOCKED] ?: false
            prefs[Keys.VIP_THEME_ID] = if (unlocked) themeId else "morning_blue"
        }
    }

    suspend fun setVipJoystickShape(shapeId: String) {
        context.dataStore.edit { it[Keys.VIP_JOYSTICK_SHAPE] = shapeId }
    }

    suspend fun setVipJoystickLightTrail(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VIP_JOYSTICK_LIGHT_TRAIL] = enabled }
    }

    suspend fun setVipLightBreathingGlow(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VIP_LIGHT_BREATHING_GLOW] = enabled }
    }

    suspend fun addDrivingReport(record: DrivingReportRecord) {
        context.dataStore.edit { prefs ->
            val current = DrivingReportRecord.decodeList(prefs[Keys.VIP_DRIVING_REPORTS_JSON]).toMutableList()
            current.add(0, record)
            val trimmed = current.take(DrivingReportRecord.MAX_SAVED_REPORTS)
            prefs[Keys.VIP_DRIVING_REPORTS_JSON] = DrivingReportRecord.encodeList(trimmed)
        }
    }

    suspend fun recordMedalUnlockDates(medalIds: Collection<String>, dateStr: String) {
        if (medalIds.isEmpty()) return
        context.dataStore.edit { prefs ->
            val map = parseStringMap(prefs[Keys.VIP_MEDAL_UNLOCK_DATES_JSON]).toMutableMap()
            var changed = false
            for (id in medalIds) {
                if (!map.containsKey(id)) {
                    map[id] = dateStr
                    changed = true
                }
            }
            if (changed) {
                prefs[Keys.VIP_MEDAL_UNLOCK_DATES_JSON] = encodeStringMap(map)
            }
        }
    }

    suspend fun incrementVipConnectionCount() {
        context.dataStore.edit { prefs ->
            val cur = (prefs[Keys.VIP_CONN_COUNT] ?: 0) + 1
            prefs[Keys.VIP_CONN_COUNT] = cur
        }
    }

    suspend fun incrementVipHornCount() {
        context.dataStore.edit { prefs ->
            val cur = (prefs[Keys.VIP_HORN_COUNT] ?: 0) + 1
            prefs[Keys.VIP_HORN_COUNT] = cur
        }
    }

    suspend fun incrementVipDirectionSwitchCount(switchesInLast60s: Int = 0) {
        context.dataStore.edit { prefs ->
            val cur = (prefs[Keys.VIP_DIR_SWITCH_COUNT] ?: 0) + 1
            prefs[Keys.VIP_DIR_SWITCH_COUNT] = cur
            val prevPeak = prefs[Keys.VIP_MAX_SWITCHES_60S] ?: 0
            if (switchesInLast60s > prevPeak) {
                prefs[Keys.VIP_MAX_SWITCHES_60S] = switchesInLast60s
            }
        }
    }

    suspend fun incrementVipDebugHexSentCount() {
        context.dataStore.edit { prefs ->
            val cur = (prefs[Keys.VIP_DEBUG_HEX_SENT_COUNT] ?: 0) + 1
            prefs[Keys.VIP_DEBUG_HEX_SENT_COUNT] = cur
        }
    }

    suspend fun unlockVipProtocolEngineer() {
        context.dataStore.edit { prefs ->
            prefs[Keys.VIP_PROTOCOL_ENGINEER_UNLOCKED] = true
        }
    }

    suspend fun recordVipConnectedDurationSeconds(currentConnectedSeconds: Long) {
        if (currentConnectedSeconds <= 0L) return
        context.dataStore.edit { prefs ->
            val prevLongestConn = prefs[Keys.VIP_LONGEST_CONN_SEC] ?: 0L
            if (currentConnectedSeconds > prevLongestConn) {
                prefs[Keys.VIP_LONGEST_CONN_SEC] = currentConnectedSeconds
            }
        }
    }

    suspend fun recordVipDrivingTickSeconds(addedSeconds: Long, currentSessionSeconds: Long) {
        if (addedSeconds <= 0L && currentSessionSeconds <= 0L) return
        context.dataStore.edit { prefs ->
            val prevTotal = prefs[Keys.VIP_TOTAL_DRIVE_SEC] ?: 0L
            val prevLongest = prefs[Keys.VIP_LONGEST_CONT_SEC] ?: 0L
            prefs[Keys.VIP_TOTAL_DRIVE_SEC] = prevTotal + addedSeconds.coerceAtLeast(0L)
            if (currentSessionSeconds > prevLongest) {
                prefs[Keys.VIP_LONGEST_CONT_SEC] = currentSessionSeconds
            }
        }
    }

    suspend fun saveCustomProfiles(profiles: List<ActionProtocolProfile>) {
        val arr = JSONArray()
        profiles.forEach { arr.put(it.toStorageJson()) }
        context.dataStore.edit { it[Keys.CUSTOM_PROFILES_JSON] = arr.toString() }
    }

    suspend fun setProtocolForDevice(mac: String?, protocolId: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_PROTOCOL_ID] = protocolId
            if (!mac.isNullOrBlank()) {
                val map = parseStringMap(prefs[Keys.MAC_TO_PROTOCOL_JSON]).toMutableMap()
                map[mac] = protocolId
                prefs[Keys.MAC_TO_PROTOCOL_JSON] = encodeStringMap(map)
            }
        }
    }

    suspend fun setCharacteristicForDevice(mac: String, serviceUuid: String, charUuid: String) {
        context.dataStore.edit { prefs ->
            val map = parseCharMap(prefs[Keys.MAC_TO_CHAR_JSON]).toMutableMap()
            map[mac] = SavedCharacteristicSelection(serviceUuid, charUuid)
            prefs[Keys.MAC_TO_CHAR_JSON] = encodeCharMap(map)
        }
    }

    suspend fun clearCharacteristicForDevice(mac: String) {
        context.dataStore.edit { prefs ->
            val map = parseCharMap(prefs[Keys.MAC_TO_CHAR_JSON]).toMutableMap()
            map.remove(mac)
            prefs[Keys.MAC_TO_CHAR_JSON] = encodeCharMap(map)
        }
    }

    suspend fun setDeviceNickname(mac: String, nickname: String) {
        context.dataStore.edit { prefs ->
            val map = parseStringMap(prefs[Keys.MAC_TO_NICKNAME_JSON]).toMutableMap()
            if (nickname.isBlank()) {
                map.remove(mac)
            } else {
                map[mac] = nickname.trim()
            }
            prefs[Keys.MAC_TO_NICKNAME_JSON] = encodeStringMap(map)
        }
    }

    suspend fun setAppDeadzonePercent(percent: Int) {
        context.dataStore.edit { it[Keys.DEADZONE_PERCENT] = percent.coerceIn(5, 25) }
    }

    suspend fun setSpeedCurve(curve: String) {
        context.dataStore.edit { it[Keys.SPEED_CURVE] = curve }
    }

    suspend fun setCarSpeedLimitL(limitL: Int) {
        val clampedL = limitL.coerceIn(10, 100)
        context.dataStore.edit { prefs ->
            prefs[Keys.CAR_SPEED_LIMIT_L] = clampedL
            val currentMin = prefs[Keys.MIN_START_DUTY] ?: 25
            if (currentMin > clampedL) {
                prefs[Keys.MIN_START_DUTY] = clampedL
            }
        }
    }

    suspend fun setMinStartDuty(duty: Int) {
        context.dataStore.edit { prefs ->
            val limitL = prefs[Keys.CAR_SPEED_LIMIT_L] ?: 40
            prefs[Keys.MIN_START_DUTY] = duty.coerceIn(0, limitL)
        }
    }

    suspend fun setSendFrequencyHz(hz: Int) {
        context.dataStore.edit { it[Keys.SEND_FREQ_HZ] = hz.coerceIn(10, 30) }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTIC_ENABLED] = enabled }
    }

    suspend fun setJoystickOnLeft(onLeft: Boolean) {
        context.dataStore.edit { it[Keys.JOYSTICK_ON_LEFT] = onLeft }
    }

    suspend fun setHorizontalBehavior(behavior: String) {
        context.dataStore.edit { it[Keys.HORIZONTAL_BEHAVIOR] = behavior }
    }

    suspend fun setControlStyle(style: String) {
        context.dataStore.edit { it[Keys.CONTROL_STYLE] = style }
    }

    suspend fun setPhoneHornSoundEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PHONE_HORN_ENABLED] = enabled }
    }

    suspend fun setPhoneHornTone(tone: String) {
        context.dataStore.edit { it[Keys.PHONE_HORN_TONE] = tone }
    }

    suspend fun setLowVoltageAlert(enabled: Boolean, thresholdV: Float) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LOW_VOLTAGE_ENABLED] = enabled
            prefs[Keys.LOW_VOLTAGE_V] = thresholdV.coerceIn(5.0f, 8.4f)
        }
    }

    suspend fun setTeachingDissectDefaultExpanded(expanded: Boolean) {
        context.dataStore.edit { it[Keys.TEACHING_DISSECT_EXPANDED] = expanded }
    }

    suspend fun setDebugCharset(charset: String) {
        context.dataStore.edit { it[Keys.DEBUG_CHARSET] = charset }
    }

    suspend fun setDebugNewline(newline: String) {
        context.dataStore.edit { it[Keys.DEBUG_NEWLINE] = newline }
    }

    suspend fun setDebugRxBufferLimit(limit: Int) {
        context.dataStore.edit { it[Keys.DEBUG_RX_BUFFER_LIMIT] = limit.coerceAtLeast(0) }
    }

    suspend fun setDebugTxIntervalMs(ms: Int) {
        context.dataStore.edit { it[Keys.DEBUG_TX_INTERVAL_MS] = ms.coerceAtLeast(0) }
    }

    suspend fun setDebugEchoDetection(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DEBUG_ECHO_DETECTION] = enabled }
    }

    suspend fun setDebugSplitRatio(ratio: Float) {
        context.dataStore.edit { it[Keys.DEBUG_SPLIT_RATIO] = ratio.coerceIn(0.20f, 0.75f) }
    }

    suspend fun setDebugKeypadColumns(columns: Int) {
        context.dataStore.edit { it[Keys.DEBUG_KEYPAD_COLUMNS] = columns.coerceIn(1, 6) }
    }

    suspend fun setDebugKeypadStretchFill(stretch: Boolean) {
        context.dataStore.edit { it[Keys.DEBUG_KEYPAD_STRETCH_FILL] = stretch }
    }

    suspend fun saveDebugKeypadButtons(buttons: List<DebugKeypadButton>) {
        context.dataStore.edit {
            it[Keys.DEBUG_KEYPAD_BUTTONS_JSON] = DebugKeypadButton.encodeList(buttons)
        }
    }

    suspend fun resetDebugSettingsToDefault() {
        context.dataStore.edit { prefs ->
            prefs[Keys.DEBUG_CHARSET] = "UTF-8"
            prefs[Keys.DEBUG_NEWLINE] = "\r\n"
            prefs[Keys.DEBUG_RX_BUFFER_LIMIT] = 2000
            prefs[Keys.DEBUG_TX_INTERVAL_MS] = 20
            prefs[Keys.DEBUG_ECHO_DETECTION] = true
            prefs[Keys.DEBUG_SPLIT_RATIO] = 0.45f
            prefs[Keys.DEBUG_KEYPAD_COLUMNS] = 3
            prefs[Keys.DEBUG_KEYPAD_STRETCH_FILL] = false
            prefs[Keys.DEBUG_KEYPAD_BUTTONS_JSON] = DebugKeypadButton.encodeList(
                DebugKeypadButton.createDefaultKeypadButtons()
            )
        }
    }

    private fun parseProfilesList(raw: String): List<ActionProtocolProfile> {
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<ActionProtocolProfile>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                ProtocolValidator.parseJsonObject(obj).getOrNull()?.let { list.add(it) }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseStringMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optString(k, "")
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun encodeStringMap(map: Map<String, String>): String {
        val obj = JSONObject()
        for ((k, v) in map) obj.put(k, v)
        return obj.toString()
    }

    private fun parseCharMap(raw: String?): Map<String, SavedCharacteristicSelection> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, SavedCharacteristicSelection>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val item = obj.optJSONObject(k) ?: continue
                val sUuid = item.optString("serviceUuid", "")
                val cUuid = item.optString("characteristicUuid", "")
                if (sUuid.isNotBlank() && cUuid.isNotBlank()) {
                    map[k] = SavedCharacteristicSelection(sUuid, cUuid)
                }
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun encodeCharMap(map: Map<String, SavedCharacteristicSelection>): String {
        val obj = JSONObject()
        for ((k, v) in map) {
            val item = JSONObject().apply {
                put("serviceUuid", v.serviceUuid)
                put("characteristicUuid", v.characteristicUuid)
            }
            obj.put(k, item)
        }
        return obj.toString()
    }
}
