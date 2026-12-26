package com.example.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Original neutral line pictograms.
 * Their names/types are kept for existing screen callers; no branded paths are included.
 */
object AppIcons {
    val Bluetooth = outline("Connection") {
        line(8f, 5f, 16f, 5f, 16f, 10f, 8f, 10f, 8f, 5f)
        line(8f, 14f, 16f, 14f, 16f, 19f, 8f, 19f, 8f, 14f)
        line(12f, 10f, 12f, 14f)
        line(4f, 7f, 8f, 7f)
        line(16f, 17f, 20f, 17f)
    }
    val Joystick = outline("Joystick") {
        line(5f, 16f, 19f, 16f, 19f, 20f, 5f, 20f, 5f, 16f)
        line(12f, 16f, 10f, 8f)
        line(7f, 8f, 7f, 4f, 13f, 4f, 13f, 8f, 7f, 8f)
    }
    val Terminal = outline("Terminal") {
        line(3f, 5f, 21f, 5f, 21f, 19f, 3f, 19f, 3f, 5f)
        line(6f, 9f, 10f, 12f, 6f, 15f)
        line(13f, 15f, 18f, 15f)
    }
    val RecordTimeline = outline("RecordTimeline") {
        line(6f, 4f, 6f, 20f)
        for (y in listOf(5f, 12f, 19f)) {
            line(5f, y, 7f, y)
            line(11f, y, 20f, y)
        }
    }
    val HelpCircle = outline("Help") {
        octagon(12f, 12f, 9f)
        line(9f, 9f, 10f, 7f, 14f, 7f, 15f, 9f, 12f, 12f, 12f, 14f)
        line(12f, 17f, 12f, 17.2f)
    }
    val VipCrown = outline("Achievement") {
        line(4f, 7f, 8f, 11f, 12f, 4f, 16f, 11f, 20f, 7f, 18f, 17f, 6f, 17f, 4f, 7f)
        line(7f, 20f, 17f, 20f)
    }
    val DataDissect = outline("DataDissect") {
        line(3f, 6f, 21f, 6f, 21f, 12f, 3f, 12f, 3f, 6f)
        line(9f, 6f, 9f, 12f)
        line(15f, 6f, 15f, 12f)
        line(6f, 14f, 6f, 18f, 3f, 18f)
        line(12f, 14f, 12f, 20f)
        line(18f, 14f, 18f, 18f, 21f, 18f)
    }
    val RotateCcw = rotation("Counterclockwise", false)
    val RotateCw = rotation("Clockwise", true)
    val Horn = outline("Horn") {
        line(3f, 10f, 8f, 10f, 15f, 5f, 15f, 19f, 8f, 14f, 3f, 14f, 3f, 10f)
        line(18f, 9f, 20f, 12f, 18f, 15f)
    }
    val Lightbulb = outline("Light") {
        line(9f, 16f, 9f, 14f, 6f, 11f, 6f, 7f, 9f, 4f, 15f, 4f, 18f, 7f,
            18f, 11f, 15f, 14f, 15f, 16f, 9f, 16f)
        line(9f, 19f, 15f, 19f)
        line(11f, 21f, 13f, 21f)
    }
    val ScienceLab = outline("Lab") {
        line(9f, 3f, 15f, 3f)
        line(10f, 3f, 10f, 9f, 5f, 18f, 6f, 21f, 18f, 21f, 19f, 18f, 14f, 9f, 14f, 3f)
        line(8f, 15f, 16f, 15f)
    }
    val LockClosed = outline("Lock") {
        line(5f, 10f, 19f, 10f, 19f, 20f, 5f, 20f, 5f, 10f)
        line(8f, 10f, 8f, 6f, 10f, 4f, 14f, 4f, 16f, 6f, 16f, 10f)
        line(12f, 14f, 12f, 16f)
    }

    private fun outline(name: String, drawing: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = drawing
            )
        }.build()

    private fun rotation(name: String, clockwise: Boolean) = outline(name) {
        val sx = if (clockwise) 1f else -1f
        fun x(v: Float) = 12f + sx * (v - 12f)
        line(x(5f), 9f, x(8f), 5f, x(15f), 4f, x(20f), 9f, x(20f), 15f,
            x(16f), 20f, x(8f), 20f, x(4f), 15f)
        line(x(15f), 10f, x(20f), 9f, x(19f), 4f)
    }

    private fun PathBuilder.line(vararg coords: Float) {
        moveTo(coords[0], coords[1])
        for (i in 2 until coords.size step 2) lineTo(coords[i], coords[i + 1])
    }

    private fun PathBuilder.octagon(x: Float, y: Float, r: Float) {
        val s = r * 0.7f
        line(x + r, y, x + s, y + s, x, y + r, x - s, y + s, x - r, y,
            x - s, y - s, x, y - r, x + s, y - s, x + r, y)
    }
}
