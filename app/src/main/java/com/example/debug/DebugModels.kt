package com.example.debug

import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.Charset
import java.util.UUID

enum class DebugTab(val labelZh: String) {
    SERIAL("串口"),
    RECORD("记录"),
    HELP("帮助")
}

enum class EchoCheckStatus {
    IDLE,
    WAITING,
    ECHOED,     // ✓ 小车已回显
    NOT_ECHOED  // 未回显
}

enum class RecordFilterMode(val labelZh: String) {
    ALL("全部"),
    TX_ONLY("只看 TX"),
    RX_ONLY("只看 RX")
}

data class DebugKeypadButton(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val isLatching: Boolean = false,     // 自锁开关
    val pressPayload: String = label,    // 按下发送内容
    val pressIsHex: Boolean = false,     // 按下发送是否为 HEX
    val releasePayload: String = "",     // 松开发送内容
    val releaseIsHex: Boolean = false    // 松开发送是否为 HEX
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("isLatching", isLatching)
        put("pressPayload", pressPayload)
        put("pressIsHex", pressIsHex)
        put("releasePayload", releasePayload)
        put("releaseIsHex", releaseIsHex)
    }

    companion object {
        fun fromJson(obj: JSONObject): DebugKeypadButton {
            val lbl = obj.optString("label", "按钮")
            return DebugKeypadButton(
                id = obj.optString("id").takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                label = lbl,
                isLatching = obj.optBoolean("isLatching", false),
                pressPayload = obj.optString("pressPayload", lbl),
                pressIsHex = obj.optBoolean("pressIsHex", false),
                releasePayload = obj.optString("releasePayload", ""),
                releaseIsHex = obj.optBoolean("releaseIsHex", false)
            )
        }

        /**
         * 默认 3 列 × 4 行数字键盘（1 2 3 / 4 5 6 / 7 8 9 / * 0 #）
         */
        fun createDefaultKeypadButtons(): List<DebugKeypadButton> {
            val defaultLabels = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
            return defaultLabels.map { ch ->
                DebugKeypadButton(
                    id = "default_key_$ch",
                    label = ch,
                    isLatching = false,
                    pressPayload = ch,
                    pressIsHex = false,
                    releasePayload = "",
                    releaseIsHex = false
                )
            }
        }

        fun encodeList(list: List<DebugKeypadButton>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun decodeList(jsonStr: String?): List<DebugKeypadButton> {
            if (jsonStr.isNullOrBlank()) return createDefaultKeypadButtons()
            return try {
                val arr = JSONArray(jsonStr)
                val out = ArrayList<DebugKeypadButton>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    out.add(fromJson(obj))
                }
                if (out.isEmpty()) createDefaultKeypadButtons() else out
            } catch (_: Exception) {
                createDefaultKeypadButtons()
            }
        }
    }
}

data class DebugSerialChunk(
    val id: Long,
    val timestampMs: Long,
    val bytes: ByteArray,
    val isSimulated: Boolean
)

object DebugHexCodec {

    /**
     * 解析灵活格式的十六进制输入：
     * 可以用空格、减号或其他分隔符（逗号、冒号、下划线、换行）分隔，也可以连写（48 65 6C、48-65-6C、48656C 都合法，大小写均可）。
     * 若包含非法字符或有效十六进制位数为奇数/为空，返回 null。
     */
    fun parseFlexibleHex(input: String): ByteArray? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val sb = StringBuilder(trimmed.length)
        for (ch in trimmed) {
            when {
                ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F' -> sb.append(ch)
                ch == ' ' || ch == '-' || ch == ':' || ch == ',' || ch == ';' ||
                    ch == '_' || ch == '\t' || ch == '\r' || ch == '\n' -> {
                    // 允许的分隔符
                }
                else -> return null // 非法字符
            }
        }

        if (sb.isEmpty() || sb.length % 2 != 0) return null
        val out = ByteArray(sb.length / 2)
        for (i in out.indices) {
            val pair = sb.substring(i * 2, i * 2 + 2)
            val v = pair.toIntOrNull(16) ?: return null
            out[i] = v.toByte()
        }
        return out
    }

    fun resolveCharset(encodingName: String): Charset {
        return try {
            if (encodingName.equals("GBK", ignoreCase = true)) {
                Charset.forName("GBK")
            } else {
                Charsets.UTF_8
            }
        } catch (_: Exception) {
            Charsets.UTF_8
        }
    }

    fun decodeBytesWithCharset(bytes: ByteArray, encodingName: String): String {
        if (bytes.isEmpty()) return ""
        return try {
            String(bytes, resolveCharset(encodingName))
        } catch (_: Exception) {
            String(bytes, Charsets.UTF_8)
        }
    }
}
