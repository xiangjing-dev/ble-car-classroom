package com.example.protocol

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AppDivider
import com.example.ui.components.AppPrimaryButton
import com.example.ui.components.AppSectionCard
import com.example.ui.components.AppSectionHeader
import com.example.ui.components.AppSmallBadge
import com.example.ui.components.AppTextActionButton
import com.example.ui.theme.Theme

/**
 * 协议档案页：
 * 1. 标题行右侧只保留“更多”，点开弹出菜单（从剪贴板导入 JSON、复制“提取提示词”、协议向导、查看提取提示词）。
 *    “查看提取提示词”点开后是一个全屏文本预览，带“复制”按钮。
 * 2. 协议列表每一项只保留：名称、一行 13sp 的说明文字、右侧一个状态。
 *    当前使用的协议显示“使用中”（ac 色小字）；其他协议不显示状态。点整行就是设为使用。
 * 3. 编辑、复制、导出、删除四个操作收进每行最右端的“⋯”图标按钮，点开是菜单；删除用 dg 色。内置档案没有“⋯”菜单。
 * 4. “内置”小标签单行显示。
 * 5. 底部“新建协议”主按钮文字使用 onAc 令牌。
 */
@Composable
fun ProtocolManagementScreen(
    activeProtocol: SelectedProtocol,
    customProfiles: List<ActionProtocolProfile>,
    connectedDeviceMac: String?,
    onBack: () -> Unit,
    onUseProtocol: (String) -> Unit,
    onNewProtocol: () -> Unit,
    onEditProtocol: (ActionProtocolProfile) -> Unit,
    onDuplicateProtocol: (ActionProtocolProfile) -> Unit,
    onDeleteProtocol: (String) -> Unit,
    onStartWizard: (ActionProtocolProfile, Boolean) -> Unit,
    onSaveImportedProfile: (ActionProtocolProfile, Boolean) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current

    var showMoreMenu by remember { mutableStateOf(false) }
    var showPromptPreview by remember { mutableStateOf(false) }
    var openItemMenuProfileId by remember { mutableStateOf<String?>(null) }
    var importedPreviewProfile by remember { mutableStateOf<ActionProtocolProfile?>(null) }
    var importedValidation by remember { mutableStateOf<ProtocolValidationResult?>(null) }
    var manualPasteDialogVisible by remember { mutableStateOf(false) }
    var manualPasteText by remember { mutableStateOf("") }
    var askEnterWizardProfile by remember { mutableStateOf<ActionProtocolProfile?>(null) }

    BackHandler {
        if (showPromptPreview) {
            showPromptPreview = false
        } else {
            onBack()
        }
    }

    fun handleRawJsonImport(rawText: String) {
        val parsedResult = ProtocolValidator.parseFromClipboardText(rawText)
        parsedResult.fold(
            onSuccess = { profile ->
                val v = ProtocolValidator.validate(profile)
                if (!v.isValidToSave) {
                    onShowMessage("导入校验失败：${v.errors.firstOrNull() ?: "字段不合法"}")
                } else {
                    importedPreviewProfile = profile
                    importedValidation = v
                }
            },
            onFailure = { err ->
                onShowMessage(err.message ?: "剪贴板中没有合法的协议 JSON")
            }
        )
    }

    fun triggerImportFromClipboard() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
        if (clipText.isNullOrBlank()) {
            manualPasteText = ""
            manualPasteDialogVisible = true
        } else {
            handleRawJsonImport(clipText)
        }
    }

    fun triggerCopyExtractionPrompt() {
        copyToClipboard(context, "提取提示词", EXTRACTION_PROMPT_TEXT)
        onShowMessage("已将“提取提示词”完整复制到剪贴板")
    }

    fun triggerOpenWizard() {
        val defaultActions: MutableMap<String, String?> =
            ActionKey.entries.associate { it.jsonKey to (null as String?) }.toMutableMap()
        defaultActions[ActionKey.STOP.jsonKey] = "S"
        val newWizardProfile = ActionProtocolProfile(
            name = "我的小车协议",
            actions = defaultActions
        )
        onStartWizard(newWizardProfile, true)
    }

    if (showPromptPreview) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("prompt_fullscreen_preview"),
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
                        onClick = { showPromptPreview = false },
                        modifier = Modifier.testTag("btn_prompt_preview_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = Theme.tx
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "查看提取提示词",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Theme.tx,
                        modifier = Modifier.weight(1f)
                    )
                    AppTextActionButton(
                        text = "复制",
                        onClick = { triggerCopyExtractionPrompt() },
                        modifier = Modifier.testTag("btn_prompt_preview_copy")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                AppSectionCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                        Text(
                            text = EXTRACTION_PROMPT_TEXT,
                            color = Theme.tx,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
        return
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
            // 顶部标题栏：右侧只保留“更多”
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("protocol_mgmt_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Theme.tx
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "协议档案",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Theme.tx,
                    modifier = Modifier.weight(1f)
                )

                Box {
                    AppTextActionButton(
                        text = "更多",
                        onClick = { showMoreMenu = true },
                        modifier = Modifier.testTag("btn_protocol_more_menu")
                    )
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false },
                        modifier = Modifier.background(Theme.card)
                    ) {
                        DropdownMenuItem(
                            text = { Text("从剪贴板导入 JSON", color = Theme.tx, fontSize = 15.sp) },
                            onClick = {
                                showMoreMenu = false
                                triggerImportFromClipboard()
                            },
                            modifier = Modifier.testTag("menu_import_json_clipboard")
                        )
                        DropdownMenuItem(
                            text = { Text("复制“提取提示词”", color = Theme.tx, fontSize = 15.sp) },
                            onClick = {
                                showMoreMenu = false
                                triggerCopyExtractionPrompt()
                            },
                            modifier = Modifier.testTag("menu_copy_extraction_prompt")
                        )
                        DropdownMenuItem(
                            text = { Text("协议向导", color = Theme.tx, fontSize = 15.sp) },
                            onClick = {
                                showMoreMenu = false
                                triggerOpenWizard()
                            },
                            modifier = Modifier.testTag("menu_open_protocol_wizard")
                        )
                        DropdownMenuItem(
                            text = { Text("查看提取提示词", color = Theme.tx, fontSize = 15.sp) },
                            onClick = {
                                showMoreMenu = false
                                showPromptPreview = true
                            },
                            modifier = Modifier.testTag("menu_view_extraction_prompt")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 档案列表（一张无边框分组卡片包含内置档案与自定义档案，用 1dp ln 线分隔）
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppSectionHeader(
                            title = if (!connectedDeviceMac.isNullOrBlank()) {
                                "可用协议（按设备 $connectedDeviceMac 记忆）"
                            } else {
                                "可用协议"
                            }
                        )
                        AppSectionCard {
                            // 1. 内置档案「黑马赛车杯·手柄帧」（没有“⋯”菜单，点击整行设为使用）
                            val isBuiltinSelected = activeProtocol is SelectedProtocol.BuiltinGamepad
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 64.dp)
                                    .testTag("protocol_card_builtin")
                                    .clickable { onUseProtocol(BUILTIN_GAMEPAD_PROTOCOL_ID) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = BUILTIN_GAMEPAD_PROTOCOL_NAME,
                                            fontSize = 15.sp,
                                            color = Theme.tx,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        AppSmallBadge(text = "内置")
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "8 字节手柄帧（DD 77）· 20Hz 心跳",
                                        color = Theme.sub,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (isBuiltinSelected) {
                                    Text(
                                        text = "使用中",
                                        color = Theme.ac,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            // 2. 学生自定义动作型档案
                            customProfiles.forEach { profile ->
                                AppDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                val isSelected = activeProtocol.profileId == profile.id
                                val validation = remember(profile) { ProtocolValidator.validate(profile) }

                                val formatLabel = when (profile.format) {
                                    "ascii" -> "ASCII"
                                    "hex" -> "HEX"
                                    else -> "暂不支持"
                                }
                                val behaviorLabel = if (profile.send.behavior == "repeat") {
                                    "按住重复 ${profile.send.repeatMs}ms"
                                } else {
                                    "按下发一次"
                                }
                                val failedLabels = remember(profile.failedActions) {
                                    profile.failedActions.mapNotNull { ActionKey.fromJsonKey(it)?.labelZh }
                                }
                                val summaryText = when {
                                    profile.format == "unsupported" -> "这个协议暂不支持，请到调试模式手动发送"
                                    validation.missingStopError -> "请先配置停止指令"
                                    validation.incompleteLineFollowWarning -> ProtocolValidator.INCOMPLETE_LINE_FOLLOW_MESSAGE
                                    failedLabels.isNotEmpty() -> "测试异常：${failedLabels.joinToString("、")}"
                                    else -> "$formatLabel · $behaviorLabel · 停止：${profile.getAction(ActionKey.STOP) ?: "未配置"}"
                                }
                                val summaryColor = if (
                                    profile.format == "unsupported" ||
                                    validation.missingStopError ||
                                    validation.incompleteLineFollowWarning ||
                                    failedLabels.isNotEmpty()
                                ) {
                                    Theme.dg
                                } else {
                                    Theme.sub
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 64.dp)
                                        .testTag("protocol_card_${profile.id}")
                                        .clickable {
                                            if (profile.format == "unsupported") {
                                                onShowMessage("这个协议暂不支持，请到调试模式手动发送")
                                            } else if (validation.missingStopError) {
                                                onShowMessage("请先配置停止指令")
                                                onEditProtocol(profile)
                                            } else {
                                                onUseProtocol(profile.id)
                                                if (validation.incompleteLineFollowWarning) {
                                                    onShowMessage(ProtocolValidator.INCOMPLETE_LINE_FOLLOW_MESSAGE)
                                                }
                                            }
                                        }
                                        .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp)
                                    ) {
                                        Text(
                                            text = profile.name,
                                            fontSize = 15.sp,
                                            color = Theme.tx,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = summaryText,
                                            color = summaryColor,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        if (isSelected) {
                                            Text(
                                                text = "使用中",
                                                color = Theme.ac,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }

                                        Box {
                                            IconButton(
                                                onClick = { openItemMenuProfileId = profile.id },
                                                modifier = Modifier
                                                    .testTag("btn_protocol_item_more_${profile.id}")
                                                    .semantics { contentDescription = "更多操作" }
                                            ) {
                                                Text(
                                                    text = "⋯",
                                                    color = Theme.sub,
                                                    fontSize = 18.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }

                                            DropdownMenu(
                                                expanded = openItemMenuProfileId == profile.id,
                                                onDismissRequest = {
                                                    if (openItemMenuProfileId == profile.id) {
                                                        openItemMenuProfileId = null
                                                    }
                                                },
                                                modifier = Modifier.background(Theme.card)
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("编辑", color = Theme.tx, fontSize = 15.sp) },
                                                    onClick = {
                                                        openItemMenuProfileId = null
                                                        onEditProtocol(profile)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("复制", color = Theme.tx, fontSize = 15.sp) },
                                                    onClick = {
                                                        openItemMenuProfileId = null
                                                        onDuplicateProtocol(profile)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("导出", color = Theme.tx, fontSize = 15.sp) },
                                                    onClick = {
                                                        openItemMenuProfileId = null
                                                        val jsonStr = profile.toExportJsonString(pretty = true)
                                                        copyToClipboard(context, profile.name, jsonStr)
                                                        shareText(context, "${profile.name} - 蓝牙小车协议 JSON", jsonStr)
                                                        onShowMessage("已复制 JSON 到剪贴板并调起分享")
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("删除", color = Theme.dg, fontSize = 15.sp) },
                                                    onClick = {
                                                        openItemMenuProfileId = null
                                                        onDeleteProtocol(profile.id)
                                                    }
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

            Spacer(modifier = Modifier.height(8.dp))

            // 底部唯一主按钮：新建协议
            AppPrimaryButton(
                text = "新建协议",
                onClick = onNewProtocol,
                modifier = Modifier.testTag("btn_new_protocol")
            )
        }
    }

    // 剪贴板为空或手动粘贴备用弹窗
    if (manualPasteDialogVisible) {
        AlertDialog(
            onDismissRequest = { manualPasteDialogVisible = false },
            containerColor = Theme.card,
            titleContentColor = Theme.tx,
            textContentColor = Theme.sub,
            shape = RoundedCornerShape(16.dp),
            title = { Text("粘贴协议 JSON", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Theme.tx) },
            text = {
                Column {
                    Text(
                        text = "请粘贴协议 JSON（支持自动剥离 ```json 代码块）：",
                        fontSize = 13.sp,
                        color = Theme.sub
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = manualPasteText,
                        onValueChange = { manualPasteText = it },
                        placeholder = { Text("在此粘贴 JSON…") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                    )
                }
            },
            confirmButton = {
                AppTextActionButton(
                    text = "解析预览",
                    onClick = {
                        manualPasteDialogVisible = false
                        handleRawJsonImport(manualPasteText)
                    }
                )
            },
            dismissButton = {
                AppTextActionButton(
                    text = "取消",
                    onClick = { manualPasteDialogVisible = false }
                )
            }
        )
    }

    // 导入 JSON 解析成功后的预览表弹窗
    val previewProfile = importedPreviewProfile
    if (previewProfile != null) {
        val vResult = importedValidation
        AlertDialog(
            onDismissRequest = { importedPreviewProfile = null },
            containerColor = Theme.card,
            titleContentColor = Theme.tx,
            textContentColor = Theme.tx,
            shape = RoundedCornerShape(16.dp),
            title = { Text("确认导入协议：${previewProfile.name}", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "格式：${previewProfile.format} | 结束符：${formatTerminatorLabel(previewProfile.terminator)} | 发送：${previewProfile.send.behavior}",
                        color = Theme.sub,
                        fontSize = 12.sp
                    )
                    if (previewProfile.format == "unsupported") {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "这个协议暂不支持，请到调试模式手动发送",
                            color = Theme.dg,
                            fontSize = 12.sp
                        )
                    }
                    if (vResult != null && vResult.warnings.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        vResult.warnings.forEach { w ->
                            Text(text = w, color = Theme.dg, fontSize = 12.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    AppDivider()
                    Spacer(modifier = Modifier.height(6.dp))

                    for (actionKey in ActionKey.entries) {
                        val content = previewProfile.actions[actionKey.jsonKey]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = actionKey.labelZh,
                                color = Theme.sub,
                                fontSize = 13.sp
                            )
                            Text(
                                text = if (content.isNullOrEmpty()) "未配置" else content,
                                color = if (content.isNullOrEmpty()) Theme.sub else Theme.tx,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                fontWeight = if (content.isNullOrEmpty()) FontWeight.Normal else FontWeight.Bold
                            )
                        }
                    }
                }
            },
            confirmButton = {
                AppTextActionButton(
                    text = "确认保存",
                    onClick = {
                        val saved = previewProfile
                        importedPreviewProfile = null
                        onSaveImportedProfile(saved, true)
                        askEnterWizardProfile = saved
                    }
                )
            },
            dismissButton = {
                AppTextActionButton(
                    text = "取消",
                    onClick = { importedPreviewProfile = null }
                )
            }
        )
    }

    // 保存后询问：“现在进入测试向导吗？”
    val wizardCandidate = askEnterWizardProfile
    if (wizardCandidate != null) {
        AlertDialog(
            onDismissRequest = { askEnterWizardProfile = null },
            containerColor = Theme.card,
            titleContentColor = Theme.tx,
            textContentColor = Theme.sub,
            shape = RoundedCornerShape(16.dp),
            title = { Text("协议已保存", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Theme.tx) },
            text = { Text("现在进入测试向导吗？", fontSize = 13.sp, color = Theme.sub) },
            confirmButton = {
                AppTextActionButton(
                    text = "进入测试向导",
                    onClick = {
                        askEnterWizardProfile = null
                        onStartWizard(wizardCandidate, false)
                    }
                )
            },
            dismissButton = {
                AppTextActionButton(
                    text = "稍后再说",
                    onClick = { askEnterWizardProfile = null }
                )
            }
        )
    }
}

private fun formatTerminatorLabel(term: String): String = when (term) {
    "\n", "\\n" -> "\\n"
    "\r\n", "\\r\\n" -> "\\r\\n"
    "\r", "\\r" -> "\\r"
    else -> "none"
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

private fun shareText(context: Context, subject: String, body: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        context.startActivity(Intent.createChooser(intent, "分享协议 JSON"))
    }
}
