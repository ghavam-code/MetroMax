package ir.metromax.ui.components.backgroundguide

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.R
import ir.metromax.ui.components.backgroundguide.GuidePhase.phase

/** Canvas switches animate their track and thumb without Material switch sizing or recomposition. */
@Composable
internal fun SwitchView(
    on: () -> Float,
    ring: () -> Float = { 0f },
    ringColor: Color = GuideColors.Green,
    check: Boolean = false,
) {
    Canvas(Modifier.size(GuideGeometry.SWITCH_WIDTH.dp, GuideGeometry.SWITCH_HEIGHT.dp)) {
        val fraction = on()
        val radius = size.height / 2f
        drawRoundRect(
            lerp(GuideColors.Off, GuideColors.Blue, fraction),
            cornerRadius = CornerRadius(radius)
        )
        drawCircle(
            Color.White,
            radius - 3.dp.toPx(),
            Offset(radius + (size.width - size.height) * fraction, radius)
        )
        val emphasis = ring()
        if (emphasis > 0f) {
            val padding = 4.dp.toPx()
            drawRoundRect(
                ringColor.copy(alpha = emphasis), Offset(-padding, -padding),
                Size(size.width + padding * 2f, size.height + padding * 2f),
                CornerRadius(radius + padding), style = Stroke(2.dp.toPx()),
            )
            if (check) {
                val center = Offset(-12.dp.toPx(), radius)
                drawCircle(ringColor.copy(alpha = emphasis), 5.dp.toPx(), center)
                drawLine(
                    Color.Black.copy(alpha = emphasis), center + Offset(-3.dp.toPx(), 0f),
                    center + Offset(-1.dp.toPx(), 2.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round
                )
                drawLine(
                    Color.Black.copy(alpha = emphasis), center + Offset(-1.dp.toPx(), 2.dp.toPx()),
                    center + Offset(3.dp.toPx(), -2.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round
                )
            }
        }
    }
}

/** Slides the real three-option manual-management sheet over the dimmed list. */
@Composable
internal fun BottomSheet(progress: () -> Float, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .height(GuideGeometry.SHEET_HEIGHT.dp)
            .graphicsLayer {
                val reveal = phase(progress(), GuideTimeline.SHEET_START, GuideTimeline.SHEET_END)
                translationY =
                    (size.height + GuideGeometry.INSET.dp.toPx()) * (1f - FastOutSlowInEasing.transform(
                        reveal
                    ))
                alpha = if (reveal > 0f) 1f else 0f
            }
            .background(GuideColors.Sheet, RoundedCornerShape(22.dp))
            .padding(horizontal = 20.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(GuideGeometry.SHEET_HEADER.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            ScreenText(R.string.oem_manage_manually_english, fontSize = 18)
        }
        OEM_ENGLISH_OPTIONS.forEachIndexed { index, name ->
            ManualOption(name, OEM_OPTIONS[index], OEM_OPTION_DESCRIPTIONS[index], index, progress)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(GuideGeometry.OK_HEIGHT.dp),
            contentAlignment = Alignment.Center
        ) {
            ScreenText(R.string.oem_ok, color = GuideColors.Blue, fontSize = 15)
        }
    }
}

/** The bilingual names identify each switch while the exact English subtitles match Honor settings. */
@Composable
private fun ManualOption(
    name: Int,
    persianName: Int,
    description: Int,
    index: Int,
    progress: () -> Float
) {
    val start = GuideTimeline.OPTION_START + index * GuideTimeline.OPTION_GAP
    Box(Modifier
        .fillMaxWidth()
        .height(GuideGeometry.OPTION_ROW.dp)) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ScreenText(name, fontSize = 14)
                ScreenText(persianName, color = GuideColors.Green, fontSize = 11, persian = true)
                ScreenText(description, color = GuideColors.Muted, fontSize = 10)
            }
            Spacer(Modifier.width(12.dp))
            SwitchView(
                on = { phase(progress(), start, start + GuideTimeline.OPTION_DURATION) },
                ring = { phase(progress(), start, start + GuideTimeline.OPTION_DURATION) },
                check = true,
            )
        }
        if (index < OEM_OPTIONS.lastIndex) SceneDivider(0f, Modifier.align(Alignment.BottomCenter))
    }
}

/** Paints two finite touch gestures on the same reference coordinates as the switch and OK. */
@Composable
internal fun TouchIndicator(progress: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val time = progress()
        val okGesture = time >= GuideTimeline.OK_START
        val approach = if (okGesture) phase(time, GuideTimeline.OK_START, GuideTimeline.OK_TAP)
        else phase(time, GuideTimeline.STEP_ONE_START, GuideTimeline.APPROACH_END)
        val target = if (okGesture) Offset(GuideGeometry.WIDTH / 2f, GuideGeometry.OK_Y)
        else Offset(GuideGeometry.SWITCH_X, GuideGeometry.APP_SWITCH_Y)
        val origin = target + Offset(-54f, 32f)
        val position = origin + (target - origin) * approach
        val opacity = if (okGesture) phase(time, GuideTimeline.OK_START, GuideTimeline.OK_TAP) *
                (1f - phase(time, GuideTimeline.OK_FADE, GuideTimeline.END))
        else phase(time, GuideTimeline.STEP_ONE_START, GuideTimeline.STEP_ONE_END) *
                (1f - phase(time, GuideTimeline.APP_TOUCH_FADE, GuideTimeline.APP_TOUCH_END))
        if (opacity > 0f) {
            val center = Offset(position.x.dp.toPx(), position.y.dp.toPx())
            val ripple = if (okGesture) phase(time, GuideTimeline.OK_TAP, GuideTimeline.END)
            else phase(time, GuideTimeline.APPROACH_END, GuideTimeline.APP_TAP_END)
            drawCircle(
                Color.White.copy(alpha = opacity * 0.36f),
                GuideGeometry.TOUCH_RADIUS.dp.toPx(),
                center
            )
            drawCircle(
                Color.White.copy(alpha = opacity * (1f - ripple)),
                (GuideGeometry.TOUCH_RADIUS + GuideGeometry.RIPPLE_GROWTH * ripple).dp.toPx(),
                center, style = Stroke(2.dp.toPx())
            )
        }
    }
}

/** Thin inset separators reproduce the card and sheet rows without adding layout height. */
@Composable
internal fun SceneDivider(inset: Float, modifier: Modifier = Modifier) {
    Canvas(modifier
        .fillMaxWidth()
        .height(0.dp)) {
        drawLine(
            GuideColors.Divider,
            Offset(inset.dp.toPx(), 0f),
            Offset(size.width - 12.dp.toPx(), 0f),
            0.5.dp.toPx()
        )
    }
}

/** Explicit text styles keep the English replica LTR and each Persian annotation RTL. */
@Composable
internal fun ScreenText(
    resource: Int,
    modifier: Modifier = Modifier,
    color: Color = GuideColors.Text,
    fontSize: Int = 14,
    persian: Boolean = false,
) {
    Text(
        stringResource(resource), modifier, color = color,
        style = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontSize = fontSize.sp,
            lineHeight = (fontSize + 3).sp,
            textDirection = if (persian) TextDirection.Rtl else TextDirection.Ltr,
            textAlign = if (persian) TextAlign.Right else TextAlign.Left,
        ),
    )
}
