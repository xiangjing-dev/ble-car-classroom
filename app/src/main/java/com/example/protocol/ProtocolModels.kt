package com.example.protocol

import org.json.JSONObject
import java.util.UUID

const val BUILTIN_GAMEPAD_PROTOCOL_ID = "builtin_heima_gamepad"
const val BUILTIN_GAMEPAD_PROTOCOL_NAME = "黑马赛车杯·手柄帧"

enum class ActionKey(val jsonKey: String, val labelZh: String, val requiredForDrive: Boolean = false) {
    FORWARD("forward", "前进"),
    BACKWARD("backward", "后退"),
    LEFT("left", "向左平移"),
    RIGHT("right", "向右平移"),
    FORWARD_LEFT("forwardLeft", "左前"),
    FORWARD_RIGHT("forwardRight", "右前"),
    BACKWARD_LEFT("backwardLeft", "左后"),
    BACKWARD_RIGHT("backwardRight", "右后"),
    ROTATE_LEFT("rotateLeft", "逆时针旋转"),
    ROTATE_RIGHT("rotateRight", "顺时针旋转"),
    STOP("stop", "停止（必填）", requiredForDrive = true),
    HORN_ON("hornOn", "喇叭开"),
    HORN_OFF("hornOff", "喇叭关"),
    LIGHT_ON("lightOn", "灯开"),
    LIGHT_OFF("lightOff", "灯关"),
    LIGHT_TOGGLE("lightToggle", "灯切换"),
    LINE_ON("lineOn", "开始巡线"),
    LINE_OFF("lineOff", "停止巡线"),
    SPEED_UP("speedUp", "加速"),
    SPEED_DOWN("speedDown", "减速");

    companion object {
        fun fromJsonKey(key: String): ActionKey? = entries.find { it.jsonKey == key }
    }
}

data class SpeedTemplate(
    val template: String = "V{n}",
    val min: Int = 0,
    val max: Int = 9
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("template", template)
        put("min", min)
        put("max", max)
    }
}

data class SendConfig(
    val behavior: String = "edge", // "edge" or "repeat"
    val repeatMs: Int = 100        // 30..500
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("behavior", behavior)
        put("repeatMs", repeatMs)
    }
}

data class ActionProtocolProfile(
    val id: String = UUID.randomUUID().toString(),
    val schema: Int = 1,
    val name: String = "新建协议",
    val format: String = "ascii", // "ascii" | "hex" | "unsupported"
    val terminator: String = "none", // "none" | "\n" | "\r\n" | "\r"
    val send: SendConfig = SendConfig(),
    val stopBetween: Boolean = false,
    val actions: Map<String, String?> = ActionKey.entries.associate { it.jsonKey to null },
    val speed: SpeedTemplate? = null,
    val note: String = "",
    val failedActions: Set<String> = emptySet() // 协议向导中标记为“不对”的动作 key
) {
    fun getAction(key: ActionKey): String? = actions[key.jsonKey]?.takeIf { it.isNotEmpty() }

    val hasValidLineFollowActions: Boolean
        get() = !getAction(ActionKey.LINE_ON).isNullOrBlank() && !getAction(ActionKey.LINE_OFF).isNullOrBlank()

    val hasIncompleteLineFollowError: Boolean
        get() = !getAction(ActionKey.LINE_ON).isNullOrBlank() && getAction(ActionKey.LINE_OFF).isNullOrBlank()

    fun toExportJsonString(pretty: Boolean = true): String {
        val root = JSONObject()
        root.put("schema", schema)
        root.put("name", name)
        root.put("format", format)
        root.put("terminator", terminator)
        root.put("send", send.toJson())
        root.put("stopBetween", stopBetween)
        val actionsObj = JSONObject()
        for (k in ActionKey.entries) {
            val v = actions[k.jsonKey]
            if (v.isNullOrEmpty()) {
                actionsObj.put(k.jsonKey, JSONObject.NULL)
            } else {
                actionsObj.put(k.jsonKey, v)
            }
        }
        root.put("actions", actionsObj)
        if (speed != null) {
            root.put("speed", speed.toJson())
        } else {
            root.put("speed", JSONObject.NULL)
        }
        root.put("note", note)
        return if (pretty) root.toString(2) else root.toString()
    }

    fun toStorageJson(): JSONObject {
        val obj = JSONObject(toExportJsonString(pretty = false))
        obj.put("_id", id)
        val failedArr = org.json.JSONArray()
        failedActions.forEach { failedArr.put(it) }
        obj.put("_failedActions", failedArr)
        return obj
    }

    companion object {
        fun createSampleStudentProfile(): ActionProtocolProfile {
            return ActionProtocolProfile(
                id = "sample_student_profile",
                schema = 1,
                name = "示例同学",
                format = "ascii",
                terminator = "none",
                send = SendConfig(behavior = "edge", repeatMs = 100),
                stopBetween = false,
                actions = mapOf(
                    "forward" to "F",
                    "backward" to "B",
                    "left" to "L",
                    "right" to "R",
                    "forwardLeft" to "G",
                    "forwardRight" to "I",
                    "backwardLeft" to "H",
                    "backwardRight" to "J",
                    "rotateLeft" to "Q",
                    "rotateRight" to "E",
                    "stop" to "S",
                    "hornOn" to "V",
                    "hornOff" to "v",
                    "lightOn" to null,
                    "lightOff" to null,
                    "lightToggle" to "W",
                    "lineOn" to null,
                    "lineOff" to null,
                    "speedUp" to null,
                    "speedDown" to null
                ),
                speed = null,
                note = "单字符 ASCII 示例协议"
            )
        }
    }
}

sealed class SelectedProtocol {
    data object BuiltinGamepad : SelectedProtocol() {
        val id: String = BUILTIN_GAMEPAD_PROTOCOL_ID
        val name: String = BUILTIN_GAMEPAD_PROTOCOL_NAME
    }
    data class CustomAction(val profile: ActionProtocolProfile) : SelectedProtocol()

    val displayName: String
        get() = when (this) {
            is BuiltinGamepad -> BUILTIN_GAMEPAD_PROTOCOL_NAME
            is CustomAction -> profile.name
        }

    val profileId: String
        get() = when (this) {
            is BuiltinGamepad -> BUILTIN_GAMEPAD_PROTOCOL_ID
            is CustomAction -> profile.id
        }
}

/**
 * 将动作内容按照档案格式（ascii 含转义和结束符 / hex 十六进制）编码为实际发送的字节数组。
 */
object ProtocolPayloadEncoder {

    fun encodeAction(profile: ActionProtocolProfile, rawContent: String): ByteArray? {
        return when (profile.format) {
            "ascii" -> {
                val unescaped = unescapeAscii(rawContent)
                val termBytes = when (profile.terminator) {
                    "\\n", "\n" -> byteArrayOf(0x0A)
                    "\\r\\n", "\r\n" -> byteArrayOf(0x0D, 0x0A)
                    "\\r", "\r" -> byteArrayOf(0x0D)
                    else -> ByteArray(0)
                }
                unescaped + termBytes
            }
            "hex" -> parseHexBytes(rawContent)
            else -> null
        }
    }

    fun encodeSpeed(profile: ActionProtocolProfile, level: Int): ByteArray? {
        val speedCfg = profile.speed ?: return null
        val clamped = level.coerceIn(speedCfg.min, speedCfg.max)
        val replacement = if (profile.format == "hex") {
            String.format("%02X", clamped and 0xFF)
        } else {
            clamped.toString()
        }
        val filled = speedCfg.template.replace("{n}", replacement)
        return encodeAction(profile, filled)
    }

    fun unescapeAscii(input: String): ByteArray {
        val out = ArrayList<Byte>(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '\\' && i + 1 < input.length) {
                when (val next = input[i + 1]) {
                    'r' -> {
                        out.add(0x0D)
                        i += 2
                    }
                    'n' -> {
                        out.add(0x0A)
                        i += 2
                    }
                    't' -> {
                        out.add(0x09)
                        i += 2
                    }
                    '\\' -> {
                        out.add('\\'.code.toByte())
                        i += 2
                    }
                    'x', 'X' -> {
                        if (i + 3 < input.length) {
                            val hexSub = input.substring(i + 2, i + 4)
                            val parsed = hexSub.toIntOrNull(16)
                            if (parsed != null) {
                                out.add(parsed.toByte())
                                i += 4
                                continue
                            }
                        }
                        out.add('\\'.code.toByte())
                        i += 1
                    }
                    else -> {
                        out.add(next.code.toByte())
                        i += 2
                    }
                }
            } else {
                val bytes = c.toString().toByteArray(Charsets.UTF_8)
                for (b in bytes) out.add(b)
                i += 1
            }
        }
        return out.toByteArray()
    }

    fun parseHexBytes(raw: String): ByteArray? {
        val cleaned = raw.replace(" ", "")
            .replace("\t", "")
            .replace("\r", "")
            .replace("\n", "")
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
        val result = ByteArray(cleaned.length / 2)
        for (i in result.indices) {
            val byteStr = cleaned.substring(i * 2, i * 2 + 2)
            val v = byteStr.toIntOrNull(16) ?: return null
            result[i] = v.toByte()
        }
        return result
    }

    fun toHexString(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        return bytes.joinToString(" ") { String.format("%02X", it.toInt() and 0xFF) }
    }

    fun toPrintableAscii(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder()
        for (b in bytes) {
            val u = b.toInt() and 0xFF
            when (u) {
                0x0D -> sb.append("\\r")
                0x0A -> sb.append("\\n")
                0x09 -> sb.append("\\t")
                in 0x20..0x7E -> sb.append(u.toChar())
                else -> sb.append(String.format("\\x%02X", u))
            }
        }
        return sb.toString()
    }

    /**
     * 将字节流转为单行可读 ASCII，所有不可见字符（非 0x20..0x7E）一律用 · 代替，不显示转义。
     */
    fun toDotAscii(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val u = b.toInt() and 0xFF
            if (u in 0x20..0x7E) {
                sb.append(u.toChar())
            } else {
                sb.append('·')
            }
        }
        return sb.toString()
    }
}

const val EXTRACTION_PROMPT_TEXT = """你是嵌入式开发助手。下面是我的小车单片机里"处理蓝牙串口接收数据"的 C 代码。请只根据代码生成一段 JSON，用来告诉手机 App 该给我的小车发什么内容。只输出 JSON，不要解释，不要加 Markdown 代码块标记。

JSON 格式：
{
  "schema": 1,
  "name": "我的名字",
  "format": "ascii",
  "terminator": "none",
  "send": { "behavior": "edge", "repeatMs": 100 },
  "stopBetween": false,
  "actions": {
    "forward": null, "backward": null, "left": null, "right": null,
    "forwardLeft": null, "forwardRight": null, "backwardLeft": null, "backwardRight": null,
    "rotateLeft": null, "rotateRight": null,
    "stop": "",
    "hornOn": null, "hornOff": null,
    "lightOn": null, "lightOff": null, "lightToggle": null,
    "lineOn": null, "lineOff": null,
    "speedUp": null, "speedDown": null
  },
  "speed": null,
  "note": ""
}

字段说明和规则：
1. format：动作内容是文本字符就写 "ascii"；是十六进制字节就写 "hex"；协议有帧头、校验等复杂结构、无法用固定内容表示时写 "unsupported"，并在 note 里用一句中文说明原因。
2. terminator：只在 ascii 时有效，表示每条指令后面需要补的结束符。看代码是否要等收到换行才处理：不需要就写 "none"，需要就写 "\n" 或 "\r\n"。
3. send.behavior：代码里没有超时、看门狗，发一次就一直执行，写 "edge"；代码里有超时或必须持续收到指令才会动，写 "repeat"，并在 repeatMs 里写合适的毫秒数。
4. actions 里每个动作写它对应的要发送的内容。ascii 例如 "F"；hex 例如 "DD 77 00 64 00 00 00 00"（用空格分隔）。代码里没有的动作一律写 null，不要编造。stop 必须填写。
5. left / right 表示向左 / 向右"平移"（麦克纳姆轮小车）；原地转向写在 rotateLeft（逆时针）和 rotateRight（顺时针）。拿不准时，在 note 里说明。
6. 如果代码用 switch-case 处理单个字符，通常就是 ascii + 单个字符。
8. 如果代码里有"开始巡线"和"停止巡线"（或循迹、巡线模式的开关）的指令，分别写在 lineOn 和 lineOff 里；代码里没有就写 null。不要把巡线指令填到前进、后退等其他字段里。
9. 只输出 JSON。

下面是我的代码："""
