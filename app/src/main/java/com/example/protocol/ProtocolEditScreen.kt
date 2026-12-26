package com.example.protocol

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AppDivider
import com.example.ui.components.AppPrimaryButton
import com.example.ui.components.AppSectionCard
import com.example.ui.components.AppSectionHeader
import com.example.ui.components.AppSwitch
import com.example.ui.components.AppTextActionButton
import com.example.ui.theme.Theme

/**
 * 协议档案编辑页（第 3.4 节与第 4 节统一规范：无边框 16dp 卡片 + 1dp ln 分隔线 + 底部唯一主按钮）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProtocolEditScreen(
    initialProfile: ActionProtocolProfile,
    hasConfirmedWheelLift: Boolean,
    onConfirmWheelLift: () -> Unit,
    onTrialSendAction: (ActionProtocolProfile, ActionKey) -> Unit,
    onSave: (ActionProtocolProfile) -> Unit,
    onCancel: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    BackHandler(onBack = onCancel)

    var name by remember { mutableStateOf(initialProfile.name) }
    var format by remember {
        mutableStateOf(
            if (initialProfile.format in listOf("ascii", "hex")) initialProfile.format else "ascii"
        )
    }
    var terminator by remember { mutableStateOf(initialProfile.terminator) }
    var sendBehavior by remember { mutableStateOf(initialProfile.send.behavior) }
    var repeatMsText by remember { mutableStateOf(initialProfile.send.repeatMs.toString()) }
    var stopBetween by remember { mutableStateOf(initialProfile.stopBetween) }
    var note by remember { mutableStateOf(initialProfile.note) }

    var enableSpeedTemplate by remember { mutableStateOf(initialProfile.speed != null) }
    var speedTemplateStr by remember { mutableStateOf(initialProfile.speed?.template ?: "V{n}") }
    var speedMinText by remember { mutableStateOf((initialProfile.speed?.min ?: 0).toString()) }
    var speedMaxText by remember { mutableStateOf((initialProfile.speed?.max ?: 9).toString()) }

    val actionMap = remember {
        mutableStateMapOf<String, String>().apply {
            for (k in ActionKey.entries) {
                put(k.jsonKey, initialProfile.actions[k.jsonKey].orEmpty())
            }
        }
    }

    var pendingTrialAction by remember { mutableStateOf<ActionKey?>(null) }

    fun buildCurrentProfile(): ActionProtocolProfile {
        val repeatVal = repeatMsText.toIntOrNull() ?: 100
        val cleanActions = ActionKey.entries.associate { k ->
            val v = actionMap[k.jsonKey]?.trim().orEmpty()
            k.jsonKey to v.ifEmpty { null }
        }
        val speedObj = if (enableSpeedTemplate) {
            SpeedTemplate(
                template = speedTemplateStr.trim(),
                min = speedMinText.toIntOrNull() ?: 0,
                max = speedMaxText.toIntOrNull() ?: 9
            )
        } else null

        return initialProfile.copy(
            name = name.trim(),
            format = format,
            terminator = if (format == "ascii") terminator else "none",
            send = SendConfig(behavior = sendBehavior, repeatMs = repeatVal),
            stopBetween = stopBetween,
            actions = cleanActions,
            speed = speedObj,
            note = note.trim()
        )
    }

    val liveProfile = buildCurrentProfile()
    val validation = ProtocolValidator.validate(liveProfile)

    fun triggerSave() {
        val current = buildCurrentProfile()
        val v = ProtocolValidator.validate(current)
        if (!v.isValidToSave) {
            onShowMessage(v.errors.firstOrNull() ?: "请检查协议填写项")
            return
        }
        if (v.missingStopError) {
            onShowMessage("请先配置停止指令（stop 必填）")
            return
        }
        onSave(current)
        if (v.incompleteLineFollowWarning) {
            onShowMessage(ProtocolValidator.INCOMPLETE_LINE_FOLLOW_MESSAGE)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Theme.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // 顶部栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Theme.tx
                    )
                }
                Text(
                    text = "编辑协议",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Theme.tx,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                // 校验错误与警告面板
                if (validation.errors.isNotEmpty() || validation.warnings.isNotEmpty() || validation.missingStopError) {
                    item {
                        AppSectionCard {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (validation.missingStopError) {
                                    Text(
                                        text = "请先配置停止指令（actions.stop 为必填项）",
                                        color = Theme.dg,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                validation.errors.forEach { err ->
                                    Text(
                                        text = err,
                                        color = Theme.dg,
                                        fontSize = 13.sp
                                    )
                                }
                                validation.warnings.forEach { warn ->
                                    Text(
                                        text = "提示：$warn",
                                        color = Theme.dg,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // 基本设置卡片
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppSectionHeader(title = "基本参数")
                        AppSectionCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                OutlinedTextField(
                                    value = name,
                                    onValueChange = { name = it },
                                    label = { Text("档案名称") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("input_protocol_name")
                                )

                                Text("指令格式", color = Theme.sub, fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilterChip(
                                        selected = format == "ascii",
                                        onClick = { format = "ascii" },
                                        label = { Text("文本字符 (ascii)") }
                                    )
                                    FilterChip(
                                        selected = format == "hex",
                                        onClick = { format = "hex" },
                                        label = { Text("十六进制字节 (hex)") }
                                    )
                                }

                                if (format == "ascii") {
                                    Text("结束符", color = Theme.sub, fontSize = 12.sp)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        val termOptions = listOf(
                                            "none" to "无 (none)",
                                            "\n" to "\\n",
                                            "\r\n" to "\\r\\n",
                                            "\r" to "\\r"
                                        )
                                        termOptions.forEach { (valKey, label) ->
                                            FilterChip(
                                                selected = terminator == valKey,
                                                onClick = { terminator = valKey },
                                                label = { Text(label) }
                                            )
                                        }
                                    }
                                }

                                Text("发送方式", color = Theme.sub, fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilterChip(
                                        selected = sendBehavior == "edge",
                                        onClick = { sendBehavior = "edge" },
                                        label = { Text("按下发一次 (edge)") }
                                    )
                                    FilterChip(
                                        selected = sendBehavior == "repeat",
                                        onClick = { sendBehavior = "repeat" },
                                        label = { Text("按住重复 (repeat)") }
                                    )
                                }

                                if (sendBehavior == "repeat") {
                                    OutlinedTextField(
                                        value = repeatMsText,
                                        onValueChange = { repeatMsText = it.filter { ch -> ch.isDigit() } },
                                        label = { Text("重复间隔 repeatMs（30–500 毫秒）") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                AppDivider()

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 56.dp)
                                        .clickable { stopBetween = !stopBetween },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "方向切换时先发停止",
                                        color = Theme.tx,
                                        fontSize = 15.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AppSwitch(
                                        checked = stopBetween,
                                        onCheckedChange = { stopBetween = it }
                                    )
                                }

                                AppDivider()

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 56.dp)
                                        .clickable { enableSpeedTemplate = !enableSpeedTemplate },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "调速滑杆模板",
                                        color = Theme.tx,
                                        fontSize = 15.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AppSwitch(
                                        checked = enableSpeedTemplate,
                                        onCheckedChange = { enableSpeedTemplate = it }
                                    )
                                }

                                if (enableSpeedTemplate) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = speedTemplateStr,
                                            onValueChange = { speedTemplateStr = it },
                                            label = { Text("模板 (含 {n})") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1.4f)
                                        )
                                        OutlinedTextField(
                                            value = speedMinText,
                                            onValueChange = { speedMinText = it.filter { c -> c.isDigit() } },
                                            label = { Text("最小档") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.weight(0.8f)
                                        )
                                        OutlinedTextField(
                                            value = speedMaxText,
                                            onValueChange = { speedMaxText = it.filter { c -> c.isDigit() } },
                                            label = { Text("最大档") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.weight(0.8f)
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = note,
                                    onValueChange = { note = it },
                                    label = { Text("备注（可选）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                // 18 个动作行（集中在同一张无边框卡片内，用 1dp ln 线分隔）
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppSectionHeader(title = "动作指令表")
                        AppSectionCard {
                            ActionKey.entries.forEachIndexed { index, actionKey ->
                                if (index > 0) {
                                    AppDivider(modifier = Modifier.padding(horizontal = 14.dp))
                                }
                                val currentVal = actionMap[actionKey.jsonKey].orEmpty()
                                val isFailedInWizard = initialProfile.failedActions.contains(actionKey.jsonKey)

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.width(104.dp)) {
                                        Text(
                                            text = actionKey.labelZh,
                                            color = if (isFailedInWizard) Theme.dg else Theme.tx,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = actionKey.jsonKey,
                                            color = Theme.sub,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }

                                    OutlinedTextField(
                                        value = currentVal,
                                        onValueChange = { actionMap[actionKey.jsonKey] = it },
                                        placeholder = {
                                            Text(
                                                text = if (format == "hex") "HEX..." else "未配置",
                                                fontSize = 12.sp
                                            )
                                        },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("input_action_${actionKey.jsonKey}")
                                    )

                                    AppTextActionButton(
                                        text = "试发",
                                        enabled = currentVal.isNotBlank(),
                                        onClick = {
                                            if (currentVal.isBlank()) {
                                                onShowMessage("请先填写「${actionKey.labelZh}」指令内容")
                                                return@AppTextActionButton
                                            }
                                            if (!hasConfirmedWheelLift) {
                                                pendingTrialAction = actionKey
                                            } else {
                                                onTrialSendAction(buildCurrentProfile(), actionKey)
                                            }
                                        },
                                        modifier = Modifier.testTag("btn_trial_${actionKey.jsonKey}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            AppPrimaryButton(
                text = "保存",
                onClick = { triggerSave() },
                modifier = Modifier.testTag("btn_save_protocol_edit")
            )
        }
    }

    // 第一次试发（本次运行）前弹出确认：“请先把小车架空，轮子离地。”
    val actionToConfirm = pendingTrialAction
    if (actionToConfirm != null) {
        AlertDialog(
            onDismissRequest = { pendingTrialAction = null },
            containerColor = Theme.card,
            titleContentColor = Theme.tx,
            textContentColor = Theme.sub,
            shape = RoundedCornerShape(16.dp),
            title = { Text("安全确认", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Theme.tx) },
            text = {
                Text(
                    text = "请先把小车架空，轮子离地。\n\n试发将发送该动作指令 600ms，随后自动连发 3 次停止指令。",
                    fontSize = 13.sp,
                    color = Theme.sub
                )
            },
            confirmButton = {
                AppTextActionButton(
                    text = "已架空，立即试发",
                    onClick = {
                        val key = actionToConfirm
                        pendingTrialAction = null
                        onConfirmWheelLift()
                        onTrialSendAction(buildCurrentProfile(), key)
                    },
                    modifier = Modifier.testTag("btn_confirm_wheel_lift")
                )
            },
            dismissButton = {
                AppTextActionButton(
                    text = "取消",
                    onClick = { pendingTrialAction = null }
                )
            }
        )
    }
}
