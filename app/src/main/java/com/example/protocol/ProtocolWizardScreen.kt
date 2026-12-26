package com.example.protocol

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AppDivider
import com.example.ui.components.AppPrimaryButton
import com.example.ui.components.AppSectionCard
import com.example.ui.components.AppSectionHeader
import com.example.ui.components.AppTextActionButton
import com.example.ui.theme.Theme

private enum class WizardTestVerdict(val labelZh: String) {
    PASSED("对"),
    FAILED("不对"),
    SKIPPED("跳过")
}

private sealed class WizardTestStep {
    data class SingleAction(val key: ActionKey) : WizardTestStep()
    data object LineFollowPair : WizardTestStep()
}

/**
 * 协议向导（逐步引导，无边框 16dp 圆角卡片 + 1dp ln 细线 + 单一底部主按钮）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProtocolWizardScreen(
    initialProfile: ActionProtocolProfile,
    onTrialSendAction: (ActionProtocolProfile, ActionKey) -> Unit,
    onTrialSendLineFollow: (ActionProtocolProfile) -> Unit = {},
    onSaveCompleted: (ActionProtocolProfile) -> Unit,
    onCancel: () -> Unit,
    onShowMessage: (String) -> Unit,
    onAllActionsPassed: () -> Unit = {}
) {
    var step by remember { mutableIntStateOf(1) } // 1..4

    var name by remember { mutableStateOf(initialProfile.name.ifBlank { "我的小车协议" }) }
    var format by remember {
        mutableStateOf(
            if (initialProfile.format in listOf("ascii", "hex")) initialProfile.format else "ascii"
        )
    }
    var terminator by remember { mutableStateOf(initialProfile.terminator) }
    var sendBehavior by remember { mutableStateOf(initialProfile.send.behavior) }
    var repeatMs by remember { mutableIntStateOf(initialProfile.send.repeatMs) }

    val actionMap = remember {
        mutableStateMapOf<String, String>().apply {
            for (k in ActionKey.entries) {
                put(k.jsonKey, initialProfile.actions[k.jsonKey].orEmpty())
            }
        }
    }

    val testVerdicts = remember { mutableStateMapOf<String, WizardTestVerdict>() }
    var currentTestIndex by remember { mutableIntStateOf(0) }
    var hasConfirmedStep3Safety by remember { mutableStateOf(false) }

    BackHandler {
        if (step > 1) step -= 1 else onCancel()
    }

    fun buildCurrentProfile(): ActionProtocolProfile {
        val cleanActions = ActionKey.entries.associate { k ->
            val v = actionMap[k.jsonKey]?.trim().orEmpty()
            k.jsonKey to v.ifEmpty { null }
        }
        val failedSet = testVerdicts.filterValues { it == WizardTestVerdict.FAILED }.keys.toSet()
        return initialProfile.copy(
            name = name.trim().ifEmpty { "我的小车协议" },
            format = format,
            terminator = if (format == "ascii") terminator else "none",
            send = SendConfig(behavior = sendBehavior, repeatMs = repeatMs),
            actions = cleanActions,
            failedActions = failedSet
        )
    }

    val configuredActions = ActionKey.entries.filter {
        !actionMap[it.jsonKey]?.trim().isNullOrEmpty()
    }

    val hasValidLineFollowPair = !actionMap[ActionKey.LINE_ON.jsonKey]?.trim().isNullOrEmpty() &&
        !actionMap[ActionKey.LINE_OFF.jsonKey]?.trim().isNullOrEmpty()

    val wizardTestSteps: List<WizardTestStep> = buildList {
        var addedLineFollowPair = false
        for (k in configuredActions) {
            if (hasValidLineFollowPair && (k == ActionKey.LINE_ON || k == ActionKey.LINE_OFF)) {
                if (!addedLineFollowPair) {
                    add(WizardTestStep.LineFollowPair)
                    addedLineFollowPair = true
                }
            } else {
                add(WizardTestStep.SingleAction(k))
            }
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
            // 顶部步骤栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { if (step > 1) step -= 1 else onCancel() }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Theme.tx
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "协议向导（$step/4）",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Theme.tx
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (step) {
                // ==================== 步骤 ①：选格式和结束符 ====================
                1 -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        AppSectionCard {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                OutlinedTextField(
                                    value = name,
                                    onValueChange = { name = it },
                                    label = { Text("协议名称") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Text("1. 指令格式", color = Theme.tx, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilterChip(
                                        selected = format == "ascii",
                                        onClick = { format = "ascii" },
                                        label = { Text("文本字符 (如 'F'、'S')") }
                                    )
                                    FilterChip(
                                        selected = format == "hex",
                                        onClick = { format = "hex" },
                                        label = { Text("十六进制字节 (HEX)") }
                                    )
                                }

                                if (format == "ascii") {
                                    Text("2. 结束符", color = Theme.tx, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(
                                            selected = terminator == "none",
                                            onClick = { terminator = "none" },
                                            label = { Text("不需要") }
                                        )
                                        FilterChip(
                                            selected = terminator == "\r\n",
                                            onClick = { terminator = "\r\n" },
                                            label = { Text("需要 \\r\\n") }
                                        )
                                        FilterChip(
                                            selected = terminator == "\n",
                                            onClick = { terminator = "\n" },
                                            label = { Text("需要 \\n") }
                                        )
                                    }
                                }

                                Text("3. 发送方式", color = Theme.tx, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilterChip(
                                        selected = sendBehavior == "edge",
                                        onClick = { sendBehavior = "edge" },
                                        label = { Text("按下发一次，松开发停止") }
                                    )
                                    FilterChip(
                                        selected = sendBehavior == "repeat",
                                        onClick = { sendBehavior = "repeat" },
                                        label = { Text("按住持续重复发送") }
                                    )
                                }
                            }
                        }

                        AppPrimaryButton(
                            text = "下一步：填写动作指令表",
                            onClick = { step = 2 },
                            modifier = Modifier.testTag("wizard_step1_next_btn")
                        )
                    }
                }

                // ==================== 步骤 ②：填动作表（必填 stop，其余可跳过） ====================
                2 -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            item {
                                AppSectionCard {
                                    ActionKey.entries.forEachIndexed { index, key ->
                                        if (index > 0) {
                                            AppDivider(modifier = Modifier.padding(horizontal = 14.dp))
                                        }
                                        val v = actionMap[key.jsonKey].orEmpty()
                                        val isFailed = testVerdicts[key.jsonKey] == WizardTestVerdict.FAILED
                                        val isLineFollowKey = key == ActionKey.LINE_ON || key == ActionKey.LINE_OFF
                                        Column(modifier = Modifier.padding(14.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Column(modifier = Modifier.width(110.dp)) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Text(
                                                            text = key.labelZh,
                                                            color = if (isFailed) Theme.dg else Theme.tx,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 13.sp
                                                        )
                                                        if (isFailed) {
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text(
                                                                text = "⚠",
                                                                color = Theme.dg,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = if (key.requiredForDrive) "必填" else "可跳过",
                                                        color = if (key.requiredForDrive) Theme.ac else Theme.sub,
                                                        fontSize = 12.sp
                                                    )
                                                }
                                                OutlinedTextField(
                                                    value = v,
                                                    onValueChange = { actionMap[key.jsonKey] = it },
                                                    placeholder = { Text("未配置（可跳过）", fontSize = 12.sp) },
                                                    singleLine = true,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            if (isFailed) {
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = if (isLineFollowKey) {
                                                        "排查提示：请检查结束符、字母大小写，以及小车是否需要重复发送（按住重复）"
                                                    } else {
                                                        "排查提示：波特率是否和蓝牙模块一致？结束符对不对？字母大小写对不对？可以去调试模式查看小车有没有回显"
                                                    },
                                                    color = Theme.dg,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        AppPrimaryButton(
                            text = "下一步：逐条测试动作",
                            onClick = {
                                val current = buildCurrentProfile()
                                val v = ProtocolValidator.validate(current)
                                if (v.missingStopError) {
                                    onShowMessage("请先配置停止指令（stop 必填）")
                                    return@AppPrimaryButton
                                }
                                if (v.incompleteLineFollowWarning) {
                                    onShowMessage(ProtocolValidator.INCOMPLETE_LINE_FOLLOW_MESSAGE)
                                    return@AppPrimaryButton
                                }
                                if (!v.isValidToSave) {
                                    onShowMessage(v.errors.firstOrNull() ?: "请检查指令格式")
                                    return@AppPrimaryButton
                                }
                                currentTestIndex = 0
                                step = 3
                            },
                            modifier = Modifier.testTag("wizard_step2_next_btn")
                        )
                    }
                }

                // ==================== 步骤 ③：逐条测试 ====================
                3 -> {
                    if (!hasConfirmedStep3Safety) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            AppSectionCard {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "测试前安全确认",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Theme.dg
                                    )
                                    Text(
                                        text = "请先把小车架空，轮子离地，并确认车已上电、蓝牙已连接。",
                                        color = Theme.tx,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "每个已配置的动作将发送 600ms 测试指令，随后自动连发 3 次停止指令。",
                                        color = Theme.sub,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            AppPrimaryButton(
                                text = "我已把小车架空，开始逐条测试",
                                onClick = { hasConfirmedStep3Safety = true },
                                modifier = Modifier.testTag("wizard_confirm_safety_btn")
                            )
                        }
                    } else if (wizardTestSteps.isEmpty()) {
                        step = 4
                    } else {
                        val safeIdx = currentTestIndex.coerceIn(0, wizardTestSteps.lastIndex)
                        when (val currentStep = wizardTestSteps[safeIdx]) {
                            is WizardTestStep.SingleAction -> {
                                val activeKey = currentStep.key
                                val activeContent = actionMap[activeKey.jsonKey].orEmpty()
                                val currentVerdict = testVerdicts[activeKey.jsonKey]

                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    AppSectionCard {
                                        Column(
                                            modifier = Modifier.padding(20.dp),
                                            verticalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            Text(
                                                text = "动作 ${safeIdx + 1} / ${wizardTestSteps.size}",
                                                color = Theme.sub,
                                                fontSize = 12.sp
                                            )
                                            Text(
                                                text = "这条指令会让车做：${activeKey.labelZh}",
                                                fontSize = 15.sp,
                                                color = Theme.tx,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Theme.bg)
                                                    .padding(14.dp)
                                            ) {
                                                Text(
                                                    text = "指令内容：$activeContent",
                                                    color = Theme.ac,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }

                                            Text(
                                                text = "车做出对应动作了吗？",
                                                color = Theme.tx,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp
                                            )

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                AppTextActionButton(
                                                    text = "对",
                                                    onClick = {
                                                        testVerdicts[activeKey.jsonKey] = WizardTestVerdict.PASSED
                                                        if (safeIdx < wizardTestSteps.lastIndex) {
                                                            currentTestIndex = safeIdx + 1
                                                        } else {
                                                            step = 4
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("wizard_verdict_pass")
                                                )

                                                AppTextActionButton(
                                                    text = "不对",
                                                    isDanger = true,
                                                    onClick = {
                                                        testVerdicts[activeKey.jsonKey] = WizardTestVerdict.FAILED
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("wizard_verdict_fail")
                                                )

                                                AppTextActionButton(
                                                    text = "跳过",
                                                    onClick = {
                                                        testVerdicts[activeKey.jsonKey] = WizardTestVerdict.SKIPPED
                                                        if (safeIdx < wizardTestSteps.lastIndex) {
                                                            currentTestIndex = safeIdx + 1
                                                        } else {
                                                            step = 4
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("wizard_verdict_skip")
                                                )
                                            }

                                            if (currentVerdict == WizardTestVerdict.FAILED) {
                                                AppDivider()
                                                Text(
                                                    text = "已标记「${activeKey.labelZh}」动作不对",
                                                    color = Theme.dg,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                                Text(
                                                    text = "波特率是否和蓝牙模块一致？结束符对不对？字母大小写对不对？可以去调试模式查看小车有没有回显",
                                                    color = Theme.sub,
                                                    fontSize = 13.sp
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    AppTextActionButton(
                                                        text = "返回动作表修改",
                                                        isDanger = true,
                                                        onClick = { step = 2 }
                                                    )
                                                    AppTextActionButton(
                                                        text = "继续下一项",
                                                        onClick = {
                                                            if (safeIdx < wizardTestSteps.lastIndex) {
                                                                currentTestIndex = safeIdx + 1
                                                            } else {
                                                                step = 4
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    AppPrimaryButton(
                                        text = "发送测试（持续 600ms 后发 3 次停止）",
                                        onClick = {
                                            onTrialSendAction(buildCurrentProfile(), activeKey)
                                        },
                                        modifier = Modifier.testTag("wizard_send_test_btn")
                                    )
                                }
                            }

                            is WizardTestStep.LineFollowPair -> {
                                val lineOnContent = actionMap[ActionKey.LINE_ON.jsonKey].orEmpty()
                                val lineOffContent = actionMap[ActionKey.LINE_OFF.jsonKey].orEmpty()
                                val currentVerdict = testVerdicts[ActionKey.LINE_ON.jsonKey]

                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    AppSectionCard {
                                        Column(
                                            modifier = Modifier.padding(20.dp),
                                            verticalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            Text(
                                                text = "动作 ${safeIdx + 1} / ${wizardTestSteps.size} · 巡线测试",
                                                color = Theme.sub,
                                                fontSize = 12.sp
                                            )
                                            Text(
                                                text = "请把小车放在黑线上，周围留出空间",
                                                fontSize = 15.sp,
                                                color = Theme.tx,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Theme.bg)
                                                    .padding(14.dp)
                                            ) {
                                                Text(
                                                    text = "开始巡线：$lineOnContent  |  停止巡线：$lineOffContent",
                                                    color = Theme.ac,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }

                                            Text(
                                                text = "小车开始巡线并且停下来了吗？",
                                                color = Theme.tx,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp
                                            )

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                AppTextActionButton(
                                                    text = "对",
                                                    onClick = {
                                                        testVerdicts[ActionKey.LINE_ON.jsonKey] = WizardTestVerdict.PASSED
                                                        testVerdicts[ActionKey.LINE_OFF.jsonKey] = WizardTestVerdict.PASSED
                                                        if (safeIdx < wizardTestSteps.lastIndex) {
                                                            currentTestIndex = safeIdx + 1
                                                        } else {
                                                            step = 4
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("wizard_verdict_pass")
                                                )

                                                AppTextActionButton(
                                                    text = "不对",
                                                    isDanger = true,
                                                    onClick = {
                                                        testVerdicts[ActionKey.LINE_ON.jsonKey] = WizardTestVerdict.FAILED
                                                        testVerdicts[ActionKey.LINE_OFF.jsonKey] = WizardTestVerdict.FAILED
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("wizard_verdict_fail")
                                                )

                                                AppTextActionButton(
                                                    text = "跳过",
                                                    onClick = {
                                                        testVerdicts[ActionKey.LINE_ON.jsonKey] = WizardTestVerdict.SKIPPED
                                                        testVerdicts[ActionKey.LINE_OFF.jsonKey] = WizardTestVerdict.SKIPPED
                                                        if (safeIdx < wizardTestSteps.lastIndex) {
                                                            currentTestIndex = safeIdx + 1
                                                        } else {
                                                            step = 4
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("wizard_verdict_skip")
                                                )
                                            }

                                            if (currentVerdict == WizardTestVerdict.FAILED) {
                                                AppDivider()
                                                Text(
                                                    text = "已标记「巡线测试」动作不对",
                                                    color = Theme.dg,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                                Text(
                                                    text = "请检查结束符、字母大小写，以及小车是否需要重复发送（按住重复）",
                                                    color = Theme.sub,
                                                    fontSize = 13.sp
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    AppTextActionButton(
                                                        text = "返回动作表修改",
                                                        isDanger = true,
                                                        onClick = { step = 2 }
                                                    )
                                                    AppTextActionButton(
                                                        text = "继续下一项",
                                                        onClick = {
                                                            if (safeIdx < wizardTestSteps.lastIndex) {
                                                                currentTestIndex = safeIdx + 1
                                                            } else {
                                                                step = 4
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    AppPrimaryButton(
                                        text = "发送测试",
                                        onClick = {
                                            onTrialSendLineFollow(buildCurrentProfile())
                                        },
                                        modifier = Modifier.testTag("wizard_send_test_btn")
                                    )
                                }
                            }
                        }
                    }
                }

                // ==================== 步骤 ④：汇总结果，保存 ====================
                4 -> {
                    val passCount = testVerdicts.values.count { it == WizardTestVerdict.PASSED }
                    val failCount = testVerdicts.values.count { it == WizardTestVerdict.FAILED }
                    val skipCount = testVerdicts.values.count { it == WizardTestVerdict.SKIPPED }

                    Column(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(22.dp),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AppSectionHeader(title = "测试结果汇总")
                                    AppSectionCard {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = name,
                                                fontSize = 15.sp,
                                                color = Theme.tx,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "通过：$passCount 项 · 不对：$failCount 项 · 跳过：$skipCount 项",
                                                color = Theme.sub,
                                                fontSize = 13.sp
                                            )
                                            if (failCount > 0) {
                                                Text(
                                                    text = "标红项排查提示：波特率是否和蓝牙模块一致？结束符对不对？字母大小写对不对？可以去调试模式查看小车有没有回显",
                                                    color = Theme.dg,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AppSectionHeader(
                                        title = "动作明细",
                                        trailing = {
                                            AppTextActionButton(
                                                text = "返回修改",
                                                onClick = { step = 2 }
                                            )
                                        }
                                    )
                                    AppSectionCard {
                                        configuredActions.forEachIndexed { index, key ->
                                            if (index > 0) {
                                                AppDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                            }
                                            val verdict = testVerdicts[key.jsonKey]
                                            val isFailed = verdict == WizardTestVerdict.FAILED
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "${key.labelZh} (${actionMap[key.jsonKey].orEmpty()})",
                                                    color = if (isFailed) Theme.dg else Theme.tx,
                                                    fontSize = 15.sp
                                                )
                                                val badgeText = when (verdict) {
                                                    WizardTestVerdict.PASSED -> "正常"
                                                    WizardTestVerdict.FAILED -> "不对"
                                                    WizardTestVerdict.SKIPPED -> "已跳过"
                                                    null -> "未测试"
                                                }
                                                val badgeColor = when (verdict) {
                                                    WizardTestVerdict.PASSED -> Theme.ok
                                                    WizardTestVerdict.FAILED -> Theme.dg
                                                    else -> Theme.sub
                                                }
                                                Text(
                                                    text = badgeText,
                                                    color = badgeColor,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        AppPrimaryButton(
                            text = "保存并使用此协议",
                            onClick = {
                                if (configuredActions.isNotEmpty() && passCount == configuredActions.size && failCount == 0 && skipCount == 0) {
                                    onAllActionsPassed()
                                }
                                onSaveCompleted(buildCurrentProfile())
                            },
                            modifier = Modifier.testTag("wizard_save_finish_btn")
                        )
                    }
                }
            }
        }
    }
}
