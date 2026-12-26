package com.example.drive

import com.example.protocol.ActionKey
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * 动作型档案的 8 方向离散化器（带 ±8° 滞回防止在 22.5° 边界抖动，固定 15% 死区）。
 *
 * 角度定义（以向右为 0°，向上/前进为 90°，逆时针为正，范围 0..360°）：
 * - Sector 0 (0°):   RIGHT (向右平移)         [337.5° .. 22.5°]
 * - Sector 1 (45°):  FORWARD_RIGHT (右前)     [22.5° .. 67.5°]
 * - Sector 2 (90°):  FORWARD (前进)           [67.5° .. 112.5°]
 * - Sector 3 (135°): FORWARD_LEFT (左前)      [112.5° .. 157.5°]
 * - Sector 4 (180°): LEFT (向左平移)          [157.5° .. 202.5°]
 * - Sector 5 (225°): BACKWARD_LEFT (左后)     [202.5° .. 247.5°]
 * - Sector 6 (270°): BACKWARD (后退)          [247.5° .. 292.5°]
 * - Sector 7 (315°): BACKWARD_RIGHT (右后)    [292.5° .. 337.5°]
 */
class ActionSectorDiscretizer {

    companion object {
        const val FIXED_DEADZONE = 0.15f
        const val HYSTERESIS_DEG = 8.0

        private val SECTOR_TO_ACTION = arrayOf(
            ActionKey.RIGHT,          // 0: 0°
            ActionKey.FORWARD_RIGHT,  // 1: 45°
            ActionKey.FORWARD,        // 2: 90°
            ActionKey.FORWARD_LEFT,   // 3: 135°
            ActionKey.LEFT,           // 4: 180°
            ActionKey.BACKWARD_LEFT,  // 5: 225°
            ActionKey.BACKWARD,       // 6: 270°
            ActionKey.BACKWARD_RIGHT  // 7: 315°
        )
    }

    private var currentSector: Int = -1

    fun reset() {
        currentSector = -1
    }

    fun evaluateDirection(normX: Float, normY: Float): ActionKey? {
        val m = hypot(normX.toDouble(), normY.toDouble()).toFloat()
        if (m < FIXED_DEADZONE) {
            currentSector = -1
            return null
        }

        val angleDeg = ((Math.toDegrees(atan2(normY.toDouble(), normX.toDouble())) + 360.0) % 360.0)

        if (currentSector in 0..7) {
            // 检查是否仍在当前扇区扩展 ±8° 滞回范围内（22.5° + 8° = 30.5°）
            val centerAngle = currentSector * 45.0
            val diff = angularDistanceDeg(angleDeg, centerAngle)
            if (diff <= 22.5 + HYSTERESIS_DEG) {
                return SECTOR_TO_ACTION[currentSector]
            }
        }

        // 进入新扇区
        val newSector = (((angleDeg + 22.5) % 360.0) / 45.0).toInt().coerceIn(0, 7)
        currentSector = newSector
        return SECTOR_TO_ACTION[newSector]
    }

    private fun angularDistanceDeg(a: Double, b: Double): Double {
        val diff = abs(a - b) % 360.0
        return if (diff > 180.0) 360.0 - diff else diff
    }
}
