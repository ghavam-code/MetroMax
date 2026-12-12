package ir.metromax.ui.map

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import ir.metromax.model.Line

internal const val TRANSFER_SCALE = 1.65f
private const val CORNER = 0.38f
private const val KEYLINE = 1.12f
private const val INTERIOR = 0.72f
private const val ARC_RADIUS = 1.5f
private const val GLYPH_MIN_PX = 7f
private val TrainInk = Color(0xFF102641)

/** Keep the route colours on the rim so that the train remains legible even on a yellow line. */
internal fun DrawScope.drawStationBadge(center: Offset, radius: Float, lines: List<Line>) {
    val transfer = lines.size > 1
    val half = if (transfer) radius * TRANSFER_SCALE else radius
    translate(center.x, center.y) {
        tile(half * KEYLINE, Color.White)
        val first = lines.firstOrNull()?.let { Color(it.color.toInt()) } ?: TrainInk
        tile(half, first)
        if (transfer) {
            val mask = Path().apply {
                addRoundRect(RoundRect(Rect(-half, -half, half, half), CornerRadius(half * CORNER)))
            }
            val reach = half * ARC_RADIUS
            clipPath(mask) {
                for (i in 1 until lines.size) {
                    val start = sectorStart(i, lines.size)
                    drawArc(
                        Color(lines[i].color.toInt()),
                        start,
                        sectorStart(i + 1, lines.size) - start,
                        true,
                        Offset(-reach, -reach),
                        Size(reach * 2, reach * 2)
                    )
                }
            }
        }
        tile(half * INTERIOR, Color.White)
        if (half >= GLYPH_MIN_PX) trainFace(half)
    }
}

/** Concentric rounded squares leave a white keyline against the tracks. */
private fun DrawScope.tile(half: Float, ink: Color) {
    drawRoundRect(ink, Offset(-half, -half), Size(half * 2, half * 2), CornerRadius(half * CORNER))
}

/** A miniature front view drawn at the same scale as the station, without loading a bitmap per stop. */
private fun DrawScope.trainFace(h: Float) {
    drawRoundRect(
        TrainInk,
        Offset(-0.4f * h, -0.5f * h),
        Size(0.8f * h, 0.84f * h),
        CornerRadius(0.14f * h)
    )
    for (side in -1..1 step 2) {
        val x = side * h
        drawRoundRect(
            Color.White, Offset(0.18f * x - 0.14f * h, -0.37f * h),
            Size(0.28f * h, 0.3f * h), CornerRadius(0.04f * h)
        )
        drawCircle(Color.White, 0.065f * h, Offset(0.23f * x, 0.16f * h))
        drawLine(TrainInk, Offset(0.2f * x, 0.28f * h), Offset(0.36f * x, 0.49f * h), 0.11f * h)
    }
}
