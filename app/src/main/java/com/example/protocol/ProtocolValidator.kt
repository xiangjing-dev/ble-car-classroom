package com.example.protocol

import org.json.JSONObject
import java.util.UUID

data class ProtocolValidationResult(
    val isValidToSave: Boolean,
    val isValidToDrive: Boolean,
    val errors: List<String>,
    val warnings: List<String>,
    val missingStopError: Boolean = false,
    val unsupportedFormatError: Boolean = false,
    val incompleteLineFollowWarning: Boolean = false
)

object ProtocolValidator {

    const val INCOMPLETE_LINE_FOLLOW_MESSAGE = "配置了开始巡线，必须同时配置停止巡线"

    /**
     * 校验动作型协议档案（导入、保存、使用前均调用）
     */
    fun validate(profile: ActionProtocolProfile): ProtocolValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (profile.schema != 1) {
            errors.add("schema 必须为 1（当前为 ${profile.schema}）")
        }
        if (profile.name.isBlank()) {
            errors.add("name（档案名称）不能为空")
        }
        if (profile.format !in listOf("ascii", "hex", "unsupported")) {
            errors.add("format 必须是 \"ascii\"、\"hex\" 或 \"unsupported\"")
        }
        if (profile.terminator !in listOf("none", "\n", "\r\n", "\r", "\\n", "\\r\\n", "\\r")) {
            errors.add("terminator 必须是 none、\\n、\\r\\n 或 \\r")
        }
        if (profile.send.behavior !in listOf("edge", "repeat")) {
            errors.add("send.behavior 必须是 \"edge\" 或 \"repeat\"")
        }
        if (profile.send.repeatMs !in 30..500) {
            errors.add("send.repeatMs 必须在 30–500 毫秒之间（当前为 ${profile.send.repeatMs}）")
        }

        // hex 格式合法性检查
        if (profile.format == "hex") {
            for (actionKey in ActionKey.entries) {
                val raw = profile.actions[actionKey.jsonKey]
                if (!raw.isNullOrBlank()) {
                    val bytes = ProtocolPayloadEncoder.parseHexBytes(raw)
                    if (bytes == null) {
                        errors.add("actions.${actionKey.jsonKey}（${actionKey.labelZh}）不是合法的十六进制（需为偶数位 0-9/A-F）")
                    }
                }
            }
            if (profile.speed != null) {
                val testFilled = profile.speed.template.replace("{n}", "00")
                if (ProtocolPayloadEncoder.parseHexBytes(testFilled) == null) {
                    errors.add("speed.template 不是合法的十六进制模板")
                }
            }
        }

        if (profile.speed != null) {
            if (!profile.speed.template.contains("{n}")) {
                errors.add("speed.template 必须包含占位符 {n}")
            }
            if (profile.speed.min > profile.speed.max) {
                errors.add("speed.min 不能大于 speed.max")
            }
        }

        val incompleteLineFollow = profile.hasIncompleteLineFollowError
        if (incompleteLineFollow) {
            warnings.add(INCOMPLETE_LINE_FOLLOW_MESSAGE)
        }

        // 警告检查（不阻止保存）
        if (profile.format in listOf("ascii", "hex")) {
            val nonNullActions = ActionKey.entries.mapNotNull { key ->
                val raw = profile.actions[key.jsonKey]?.takeIf { it.isNotEmpty() }
                if (raw != null) key to raw else null
            }

            if (nonNullActions.none { it.first != ActionKey.STOP }) {
                warnings.add("当前没有配置除“停止”以外的任何动作指令")
            }

            // 检查多个动作内容完全相同
            val groupedByContent = nonNullActions.groupBy({ it.second }, { it.first.labelZh })
            for ((content, labels) in groupedByContent) {
                if (labels.size > 1) {
                    warnings.add("多个动作的内容完全相同（\"$content\"）：${labels.joinToString("、")}")
                }
            }

            // 检查某个动作的内容是另一个动作内容的前缀
            for (i in nonNullActions.indices) {
                for (j in nonNullActions.indices) {
                    if (i == j) continue
                    val (k1, v1) = nonNullActions[i]
                    val (k2, v2) = nonNullActions[j]
                    val c1 = if (profile.format == "hex") v1.replace(" ", "").uppercase() else v1
                    val c2 = if (profile.format == "hex") v2.replace(" ", "").uppercase() else v2
                    if (c1.isNotEmpty() && c2.length > c1.length && c2.startsWith(c1)) {
                        warnings.add("「${k1.labelZh}」($v1) 是「${k2.labelZh}」($v2) 的前缀，可能被单片机误识别")
                    }
                }
            }
        }

        val isUnsupported = profile.format == "unsupported"
        val stopContent = profile.actions[ActionKey.STOP.jsonKey]
        val missingStop = !isUnsupported && stopContent.isNullOrBlank()

        val isValidToSave = errors.isEmpty()
        val isValidToDrive = isValidToSave && !isUnsupported && !missingStop

        return ProtocolValidationResult(
            isValidToSave = isValidToSave,
            isValidToDrive = isValidToDrive,
            errors = errors,
            warnings = warnings.distinct(),
            missingStopError = missingStop,
            unsupportedFormatError = isUnsupported,
            incompleteLineFollowWarning = incompleteLineFollow
        )
    }

    /**
     * 容错解析剪贴板 JSON：
     * 自动去掉 ```json 代码块标记，取第一个 `{` 到最后一个 `}` 之间的内容再解析。
     */
    fun parseFromClipboardText(rawText: String): Result<ActionProtocolProfile> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("剪贴板内容为空"))
        }

        // 去掉 markdown 代码块标记并截取第一个 '{' 到最后一个 '}'
        val withoutFence = trimmed
            .replace(Regex("```(?:json|JSON)?"), "")
            .replace("```", "")
        val firstBrace = withoutFence.indexOf('{')
        val lastBrace = withoutFence.lastIndexOf('}')
        if (firstBrace < 0 || lastBrace <= firstBrace) {
            return Result.failure(IllegalArgumentException("未找到有效的 JSON 对象（缺少 { ... }）"))
        }

        val jsonCandidate = withoutFence.substring(firstBrace, lastBrace + 1)
        return try {
            val obj = JSONObject(jsonCandidate)
            parseJsonObject(obj)
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("JSON 语法解析失败：${e.message ?: "格式错误"}"))
        }
    }

    fun parseJsonObject(obj: JSONObject): Result<ActionProtocolProfile> {
        return try {
            val id = obj.optString("_id").takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val schema = if (obj.has("schema")) obj.optInt("schema", -1) else 1
            val name = obj.optString("name", "未命名协议").trim().ifEmpty { "未命名协议" }
            val format = obj.optString("format", "ascii").trim()
            val rawTerminator = obj.optString("terminator", "none")
            val terminator = when (rawTerminator) {
                "\\n", "\n" -> "\n"
                "\\r\\n", "\r\n" -> "\r\n"
                "\\r", "\r" -> "\r"
                "none", "" -> "none"
                else -> rawTerminator
            }

            val sendObj = obj.optJSONObject("send")
            val behavior = sendObj?.optString("behavior", "edge") ?: "edge"
            val repeatMs = sendObj?.optInt("repeatMs", 100) ?: 100
            val stopBetween = obj.optBoolean("stopBetween", false)

            val actionsObj = obj.optJSONObject("actions")
            val actionsMap = mutableMapOf<String, String?>()
            for (key in ActionKey.entries) {
                if (actionsObj != null && actionsObj.has(key.jsonKey) && !actionsObj.isNull(key.jsonKey)) {
                    val v = actionsObj.optString(key.jsonKey, "")
                    actionsMap[key.jsonKey] = v.ifEmpty { null }
                } else {
                    actionsMap[key.jsonKey] = null
                }
            }

            val speedObj = if (obj.has("speed") && !obj.isNull("speed")) obj.optJSONObject("speed") else null
            val speed = if (speedObj != null) {
                SpeedTemplate(
                    template = speedObj.optString("template", "V{n}"),
                    min = speedObj.optInt("min", 0),
                    max = speedObj.optInt("max", 9)
                )
            } else null

            val note = if (obj.has("note") && !obj.isNull("note")) obj.optString("note", "") else ""

            val failedSet = mutableSetOf<String>()
            val failedArr = obj.optJSONArray("_failedActions")
            if (failedArr != null) {
                for (i in 0 until failedArr.length()) {
                    failedArr.optString(i)?.takeIf { it.isNotEmpty() }?.let { failedSet.add(it) }
                }
            }

            val profile = ActionProtocolProfile(
                id = id,
                schema = schema,
                name = name,
                format = format,
                terminator = terminator,
                send = SendConfig(behavior = behavior, repeatMs = repeatMs),
                stopBetween = stopBetween,
                actions = actionsMap,
                speed = speed,
                note = note,
                failedActions = failedSet
            )
            Result.success(profile)
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("解析协议字段出错：${e.message}"))
        }
    }
}
